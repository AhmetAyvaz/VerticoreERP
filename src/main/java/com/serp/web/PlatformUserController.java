package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.domain.user.Role;
import com.serp.domain.user.RolePermission;
import com.serp.domain.user.User;
import com.serp.domain.user.UserCompanyMembership;
import com.serp.domain.user.UserRole;
import com.serp.domain.user.UserRoleAssignment;
import com.serp.domain.user.UserStatus;
import com.serp.repository.CompanyRepository;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.RoleRepository;
import com.serp.repository.UserCompanyMembershipRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.CurrentUser;
import com.serp.service.AuditLogService;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ForbiddenOperationException;
import com.serp.service.PasswordPolicyService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Platform paneli: platform ekibinin (personel) yönetimi ve yeni şirketlere kopyalanan rol şablonları. Şirket kullanıcıları
 * (normal çalışanlar) burada YÖNETİLMEZ - her şirket kendi `/users` ekranından kendi ekibini yönetir; platform paneli tüm
 * şirketlerin kullanıcılarını tek listede göstermez (bkz. araştırma: kiracı kullanıcı yönetimi tenant panelinde kalır).
 * `GET /users` yalnızca platform personelini (is_platform_admin veya platform_only) döner. Yalnızca iki adımlı doğrulamayla
 * açılan PLATFORM oturumundaki platform yöneticisi kullanabilir.
 */
@RestController
@RequestMapping("/api/platform")
public class PlatformUserController {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.config.TemplateCompanyProperties templateCompanyProperties;

    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final UserCompanyMembershipRepository membershipRepository;
    private final RoleRepository roleRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionNodeRepository permissionNodeRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;
    private final AuditLogService auditLogService;
    private final com.serp.service.PlatformRoleService platformRoleService;

    public PlatformUserController(UserRepository userRepository, CompanyRepository companyRepository,
            UserCompanyMembershipRepository membershipRepository, RoleRepository roleRepository,
            UserRoleAssignmentRepository userRoleAssignmentRepository, RolePermissionRepository rolePermissionRepository,
            PermissionNodeRepository permissionNodeRepository, PasswordEncoder passwordEncoder,
            PasswordPolicyService passwordPolicyService, AuditLogService auditLogService,
            com.serp.service.PlatformRoleService platformRoleService) {
        this.userRepository = userRepository;
        this.companyRepository = companyRepository;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.userRoleAssignmentRepository = userRoleAssignmentRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionNodeRepository = permissionNodeRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
        this.auditLogService = auditLogService;
        this.platformRoleService = platformRoleService;
    }

    private User requirePlatformAdmin() {
        if (!AuthenticatedPrincipal.PLATFORM.equals(CurrentUser.get().scope())) {
            throw new ForbiddenOperationException("Platform işlemleri için Platform Paneli oturumu gerekir.");
        }
        User me = userRepository.findById(CurrentUser.get().userId()).orElseThrow();
        if (!Boolean.TRUE.equals(me.getIsPlatformAdmin())) {
            throw new ForbiddenOperationException("Platform yöneticisi değilsiniz.");
        }
        return me;
    }

    private void audit(User actor, Long companyId, String eventType, String message, User target) {
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, companyId != null ? companyId : actor.getCompanyId(), eventType,
                message, "User", target == null ? null : target.getId(), actor.getId(), null, null, "UPDATE", "PLATFORM", null, null, null);
    }

    // ── Kullanıcılar ──

    public record MembershipView(Long companyId, String companyName, String role, boolean active) {}

    public record UserRow(Long id, String username, String fullName, boolean active, String status, boolean platformAdmin,
            boolean platformOnly, boolean totpEnabled, String platformRoleCode, LocalDateTime lastLoginAt, List<MembershipView> memberships) {}

    private UserRow toRow(User u, Map<Long, String> companyNames) {
        List<MembershipView> ms = membershipRepository.findAll().stream()
                .filter(m -> m.getUserId().equals(u.getId()))
                .map(m -> new MembershipView(m.getCompanyId(), companyNames.get(m.getCompanyId()), m.getRole().name(),
                        Boolean.TRUE.equals(m.getIsActive())))
                .sorted(java.util.Comparator.comparing(MembershipView::companyName, java.util.Comparator.nullsLast(String::compareToIgnoreCase)))
                .toList();
        return new UserRow(u.getId(), u.getUsername(), u.getFullName(), Boolean.TRUE.equals(u.getIsActive()), String.valueOf(u.getStatus()),
                Boolean.TRUE.equals(u.getIsPlatformAdmin()), Boolean.TRUE.equals(u.getPlatformOnly()),
                Boolean.TRUE.equals(u.getTotpEnabled()), u.getPlatformRoleCode(), u.getLastLoginAt(), ms);
    }

    private Map<Long, String> companyNames() {
        return companyRepository.findAll().stream().collect(Collectors.toMap(Company::getId, Company::getName, (a, b) -> a));
    }

    @GetMapping("/users")
    public List<UserRow> users() {
        requirePlatformAdmin();
        Map<Long, String> names = companyNames();
        var allMemberships = membershipRepository.findAll().stream().collect(Collectors.groupingBy(UserCompanyMembership::getUserId));
        return userRepository.findAll().stream()
                // Yalnızca platform ekibi (personel); şirket çalışanları burada listelenmez - her şirket kendi
                // kullanıcılarını kendi /users ekranından yönetir.
                .filter(u -> Boolean.TRUE.equals(u.getIsPlatformAdmin()) || Boolean.TRUE.equals(u.getPlatformOnly()))
                .sorted(java.util.Comparator.comparing(User::getUsername, String.CASE_INSENSITIVE_ORDER))
                .map(u -> new UserRow(u.getId(), u.getUsername(), u.getFullName(), Boolean.TRUE.equals(u.getIsActive()), String.valueOf(u.getStatus()),
                        Boolean.TRUE.equals(u.getIsPlatformAdmin()), Boolean.TRUE.equals(u.getPlatformOnly()),
                        Boolean.TRUE.equals(u.getTotpEnabled()), u.getPlatformRoleCode(), u.getLastLoginAt(),
                        allMemberships.getOrDefault(u.getId(), List.of()).stream()
                                .map(m -> new MembershipView(m.getCompanyId(), names.get(m.getCompanyId()), m.getRole().name(),
                                        Boolean.TRUE.equals(m.getIsActive())))
                                .sorted(java.util.Comparator.comparing(MembershipView::companyName,
                                        java.util.Comparator.nullsLast(String::compareToIgnoreCase)))
                                .toList()))
                .toList();
    }

    public record CreateUserRequest(String username, String fullName, String password, Boolean platformAdmin, Boolean platformOnly,
            Long companyId, UserRole role, String platformRoleCode) {}

    /** Yeni kullanıcı: şirketsiz (yalnızca platform) ya da bir şirkete üye (rol ile). */
    @PostMapping("/users")
    @Transactional
    public UserRow createUser(@RequestBody CreateUserRequest req) {
        User actor = requirePlatformAdmin();
        String username = req.username() == null ? "" : req.username().trim();
        if (username.isEmpty() || req.fullName() == null || req.fullName().isBlank()) {
            throw new BusinessRuleViolationException("Kullanıcı adı ve ad soyad zorunludur.");
        }
        if (userRepository.findByUsername(username).isPresent()) {
            throw new BusinessRuleViolationException("Bu kullanıcı adı zaten kayıtlı: " + username);
        }
        boolean platformOnly = Boolean.TRUE.equals(req.platformOnly());
        boolean platformAdmin = platformOnly || Boolean.TRUE.equals(req.platformAdmin());
        Company home;
        if (platformOnly) {
            // bkz. ISLETME_KURULUM_BULGULARI.md madde 10 - şablon şirket ARTIK kullanılmaz (o
            // silinebilir olmalı); platform hesapları ayrı, kapalı "Platform Ekibi" kaydına bağlanır.
            home = companyRepository.findByIsPlatformHomeTrue()
                    .orElseGet(() -> companyRepository.findById(templateCompanyProperties.id())
                            .orElseGet(() -> companyRepository.findAll().stream().findFirst().orElseThrow()));
        } else {
            if (req.companyId() == null) {
                throw new BusinessRuleViolationException("Şirketsiz kullanıcı yalnızca 'yalnızca platform hesabı' olarak açılabilir; bir şirket seçin.");
            }
            home = companyRepository.findById(req.companyId()).orElseThrow(() -> new BusinessRuleViolationException("Şirket bulunamadı."));
        }
        List<String> violations = passwordPolicyService.validate(home.getId(), req.password());
        if (!violations.isEmpty()) {
            throw new BusinessRuleViolationException(String.join(" ", violations));
        }
        UserRole role = req.role() == null ? UserRole.MUHASEBECI : req.role();
        User u = new User();
        u.setUsername(username);
        u.setFullName(req.fullName().trim());
        u.setCompanyId(home.getId());
        u.setRole(platformOnly ? UserRole.ADMIN : role);
        u.setPasswordHash(passwordEncoder.encode(req.password()));
        u.setStatus(UserStatus.ACTIVE);
        u.setIsActive(true);
        u.setMustChangePassword(true);
        u.setIsPlatformAdmin(platformAdmin);
        u.setPlatformOnly(platformOnly);
        if (platformOnly && req.platformRoleCode() != null) {
            platformRoleService.role(req.platformRoleCode()); // var mı doğrular
            u.setPlatformRoleCode(req.platformRoleCode());
        }
        u.setCreatedAt(LocalDateTime.now());
        u.setPasswordChangedAt(LocalDateTime.now());
        u = userRepository.save(u);
        if (!platformOnly) {
            addMembership(u, home, role);
        }
        audit(actor, home.getId(), "PLATFORM_USER_CREATED", "Platform yöneticisi '" + username + "' kullanıcısını oluşturdu"
                + (platformOnly ? " (yalnızca platform)." : " (" + home.getName() + ", " + role + ")."), u);
        return toRow(u, companyNames());
    }

    public record UpdateUserRequest(String fullName, Boolean active, Boolean platformAdmin, String platformRoleCode) {}

    @PutMapping("/users/{id}")
    @Transactional
    public UserRow updateUser(@PathVariable Long id, @RequestBody UpdateUserRequest req) {
        User actor = requirePlatformAdmin();
        User u = userRepository.findById(id).orElseThrow(() -> new BusinessRuleViolationException("Kullanıcı bulunamadı."));
        boolean self = u.getId().equals(actor.getId());
        if (req.fullName() != null && !req.fullName().isBlank()) {
            u.setFullName(req.fullName().trim());
        }
        if (req.active() != null && !req.active().equals(u.getIsActive())) {
            if (self && !req.active()) {
                throw new BusinessRuleViolationException("Kendi hesabınızı pasife alamazsınız.");
            }
            u.setIsActive(req.active());
            u.setStatus(req.active() ? UserStatus.ACTIVE : UserStatus.INACTIVE);
        }
        if (req.platformAdmin() != null && !req.platformAdmin().equals(u.getIsPlatformAdmin())) {
            if (Boolean.TRUE.equals(u.getPlatformOnly()) && !req.platformAdmin()) {
                throw new BusinessRuleViolationException("Yalnızca platform hesabından platform yöneticiliği kaldırılamaz.");
            }
            if (self && !req.platformAdmin()) {
                throw new BusinessRuleViolationException("Kendi platform yöneticiliğinizi kaldıramazsınız.");
            }
            u.setIsPlatformAdmin(req.platformAdmin());
        }
        if (req.platformRoleCode() != null) {
            if (!req.platformRoleCode().isBlank()) {
                platformRoleService.role(req.platformRoleCode()); // var mı doğrular
                u.setPlatformRoleCode(req.platformRoleCode());
            } else {
                u.setPlatformRoleCode(null);
            }
        }
        userRepository.save(u);
        audit(actor, null, "PLATFORM_USER_UPDATED", "Platform yöneticisi '" + u.getUsername() + "' kullanıcısını güncelledi (aktif="
                + u.getIsActive() + ", platform=" + u.getIsPlatformAdmin() + ").", u);
        return toRow(u, companyNames());
    }

    @PostMapping("/users/{id}/reset-password")
    @Transactional
    public Map<String, Object> resetPassword(@PathVariable Long id, @RequestBody Map<String, String> body) {
        User actor = requirePlatformAdmin();
        User u = userRepository.findById(id).orElseThrow(() -> new BusinessRuleViolationException("Kullanıcı bulunamadı."));
        List<String> violations = passwordPolicyService.validate(u.getCompanyId(), body.get("password"));
        if (!violations.isEmpty()) {
            throw new BusinessRuleViolationException(String.join(" ", violations));
        }
        u.setPasswordHash(passwordEncoder.encode(body.get("password")));
        u.setMustChangePassword(true);
        u.setPasswordChangedAt(LocalDateTime.now());
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        if (u.getStatus() == UserStatus.LOCKED) {
            u.setStatus(UserStatus.ACTIVE);
        }
        userRepository.save(u);
        audit(actor, null, "PLATFORM_USER_PASSWORD_RESET", "Platform yöneticisi '" + u.getUsername() + "' kullanıcısının parolasını sıfırladı.", u);
        return Map.of("success", true);
    }

    // ── Şirket üyelikleri ──

    public record MembershipRequest(Long companyId, UserRole role) {}

    /** Kullanıcıyı şirkete üye yapar (yoksa ekler, varsa rolünü günceller) ve şirketin eşleşen rolünü atar. */
    private void addMembership(User target, Company company, UserRole role) {
        var m = membershipRepository.findByUserIdAndCompanyId(target.getId(), company.getId()).orElseGet(() -> {
            var n = new UserCompanyMembership();
            n.setUserId(target.getId());
            n.setCompanyId(company.getId());
            return n;
        });
        if (m.getId() == null && company.getMaxUsers() != null
                && membershipRepository.countByCompanyIdAndIsActiveTrue(company.getId()) >= company.getMaxUsers()) {
            throw new BusinessRuleViolationException("Lisanslı kullanıcı sayısına (" + company.getMaxUsers() + ") ulaşıldı: " + company.getName());
        }
        m.setRole(role);
        m.setIsActive(true);
        membershipRepository.save(m);
        roleRepository.findByCompanyIdOrderByNameAsc(company.getId()).stream()
                .filter(r -> role.name().equals(r.getCode())).findFirst()
                .ifPresent(r -> {
                    boolean assigned = userRoleAssignmentRepository.findByUserId(target.getId()).stream()
                            .anyMatch(a -> r.getId().equals(a.getRoleId()));
                    if (!assigned) {
                        var a = new UserRoleAssignment();
                        a.setUserId(target.getId());
                        a.setRoleId(r.getId());
                        userRoleAssignmentRepository.save(a);
                    }
                });
    }

    @PostMapping("/users/{id}/memberships")
    @Transactional
    public UserRow addMembership(@PathVariable Long id, @RequestBody MembershipRequest req) {
        User actor = requirePlatformAdmin();
        User u = userRepository.findById(id).orElseThrow(() -> new BusinessRuleViolationException("Kullanıcı bulunamadı."));
        if (Boolean.TRUE.equals(u.getPlatformOnly())) {
            throw new BusinessRuleViolationException("Yalnızca platform hesabı bir şirkete üye yapılamaz.");
        }
        if (req.companyId() == null || req.role() == null) {
            throw new BusinessRuleViolationException("Şirket ve rol seçilmelidir.");
        }
        Company c = companyRepository.findById(req.companyId()).orElseThrow(() -> new BusinessRuleViolationException("Şirket bulunamadı."));
        addMembership(u, c, req.role());
        audit(actor, c.getId(), "PLATFORM_MEMBER_ADDED", "Platform yöneticisi '" + u.getUsername() + "' kullanıcısını " + c.getName() + " şirketine "
                + req.role() + " rolüyle üye yaptı.", u);
        return toRow(u, companyNames());
    }

    @DeleteMapping("/users/{id}/memberships/{companyId}")
    @Transactional
    public UserRow removeMembership(@PathVariable Long id, @PathVariable Long companyId) {
        User actor = requirePlatformAdmin();
        User u = userRepository.findById(id).orElseThrow(() -> new BusinessRuleViolationException("Kullanıcı bulunamadı."));
        var m = membershipRepository.findByUserIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Kullanıcı bu şirkete üye değil."));
        m.setIsActive(false);
        membershipRepository.save(m);
        // O şirkete ait rol atamaları da kalkar (başka şirketteki roller korunur).
        var companyRoleIds = roleRepository.findByCompanyIdOrderByNameAsc(companyId).stream().map(Role::getId).collect(Collectors.toSet());
        userRoleAssignmentRepository.findByUserId(id).stream()
                .filter(a -> companyRoleIds.contains(a.getRoleId()))
                .forEach(userRoleAssignmentRepository::delete);
        audit(actor, companyId, "PLATFORM_MEMBER_REMOVED", "Platform yöneticisi '" + u.getUsername() + "' kullanıcısının şirket üyeliğini kaldırdı.", u);
        return toRow(u, companyNames());
    }

    // ── Rol şablonları (yeni şirketlere kopyalanan roller) ──

    public record RoleTemplate(Long id, String code, String name, String description, List<String> permissionKeys) {}

    @GetMapping("/role-templates")
    public List<RoleTemplate> roleTemplates() {
        requirePlatformAdmin();
        var keyById = permissionNodeRepository.findAll().stream()
                .collect(Collectors.toMap(com.serp.domain.user.PermissionNode::getId, com.serp.domain.user.PermissionNode::getKey));
        return roleRepository.findByCompanyIdOrderByNameAsc(templateCompanyProperties.id()).stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsSystem()))
                .map(r -> new RoleTemplate(r.getId(), r.getCode(), r.getName(), r.getDescription(),
                        rolePermissionRepository.findByRoleId(r.getId()).stream()
                                .map(rp -> keyById.get(rp.getPermissionId())).filter(java.util.Objects::nonNull).sorted().toList()))
                .toList();
    }

    public record CreateRoleTemplateRequest(String code, String name, String description) {}

    /** Yeni bir rol şablonu tanımlar (yeni şirketlere kopyalanacak). Kod benzersiz olmalı. */
    @PostMapping("/role-templates")
    @Transactional
    public RoleTemplate createRoleTemplate(@RequestBody CreateRoleTemplateRequest req) {
        requirePlatformAdmin();
        String code = req.code() == null ? "" : req.code().trim().toUpperCase();
        if (!code.matches("[A-Z][A-Z0-9_]{1,29}")) {
            throw new BusinessRuleViolationException("Rol kodu büyük harf/rakam/altçizgi ile 2-30 karakter olmalıdır.");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new BusinessRuleViolationException("Rol adı boş olamaz.");
        }
        if (roleRepository.findByCompanyIdOrderByNameAsc(templateCompanyProperties.id()).stream().anyMatch(r -> code.equals(r.getCode()))) {
            throw new BusinessRuleViolationException("Bu kodla bir rol şablonu zaten var: " + code);
        }
        Role role = new Role();
        role.setCompanyId(templateCompanyProperties.id());
        role.setCode(code);
        role.setName(req.name().trim());
        role.setDescription(req.description());
        role.setIsSystem(true);
        role.setCreatedAt(LocalDateTime.now());
        role = roleRepository.save(role);
        return new RoleTemplate(role.getId(), role.getCode(), role.getName(), role.getDescription(), List.of());
    }

    /** Rol şablonunu siler (ADMIN hariç); yalnızca yeni şirket kurulumunda kopyalanan şablonu etkiler. */
    @DeleteMapping("/role-templates/{id}")
    @Transactional
    public void deleteRoleTemplate(@PathVariable Long id) {
        requirePlatformAdmin();
        Role role = roleRepository.findByIdAndCompanyId(id, templateCompanyProperties.id())
                .filter(r -> Boolean.TRUE.equals(r.getIsSystem()))
                .orElseThrow(() -> new BusinessRuleViolationException("Şablon rol bulunamadı."));
        if ("ADMIN".equals(role.getCode())) {
            throw new BusinessRuleViolationException("Yönetici (ADMIN) rolü silinemez.");
        }
        rolePermissionRepository.deleteByRoleId(id);
        roleRepository.deleteById(id);
    }

    public record PermissionInfo(String key, String label, String level, String module) {}

    @GetMapping("/permission-catalog")
    public List<PermissionInfo> permissionCatalog() {
        requirePlatformAdmin();
        return permissionNodeRepository.findAllByOrderBySortOrderAsc().stream()
                .map(p -> new PermissionInfo(p.getKey(), p.getLabel(), String.valueOf(p.getLevel()), p.getModule()))
                .toList();
    }

    /** Şablon rolün izin kümesini değiştirir; ADMIN rolü kilitlenmeye karşı korunur. Yeni şirketler bu şablondan kopyalanır. */
    @PutMapping("/role-templates/{id}/permissions")
    @Transactional
    public RoleTemplate setTemplatePermissions(@PathVariable Long id, @RequestBody Map<String, List<String>> body) {
        User actor = requirePlatformAdmin();
        Role role = roleRepository.findByIdAndCompanyId(id, templateCompanyProperties.id())
                .filter(r -> Boolean.TRUE.equals(r.getIsSystem()))
                .orElseThrow(() -> new BusinessRuleViolationException("Şablon rol bulunamadı."));
        if ("ADMIN".equals(role.getCode())) {
            throw new BusinessRuleViolationException("Yönetici (ADMIN) rolü tüm izinlere sahiptir ve düzenlenemez.");
        }
        var idByKey = permissionNodeRepository.findAll().stream()
                .collect(Collectors.toMap(com.serp.domain.user.PermissionNode::getKey, com.serp.domain.user.PermissionNode::getId));
        List<String> keys = body.getOrDefault("keys", List.of());
        rolePermissionRepository.deleteByRoleId(id);
        rolePermissionRepository.flush();
        for (String key : keys) {
            Long pid = idByKey.get(key);
            if (pid == null) {
                throw new BusinessRuleViolationException("Bilinmeyen izin anahtarı: " + key);
            }
            RolePermission rp = new RolePermission();
            rp.setRoleId(id);
            rp.setPermissionId(pid);
            rolePermissionRepository.save(rp);
        }
        audit(actor, templateCompanyProperties.id(), "PLATFORM_ROLE_TEMPLATE_UPDATED", "Platform yöneticisi '" + role.getCode() + "' şablon rolünün izinlerini değiştirdi ("
                + keys.size() + " izin).", null);
        return roleTemplates().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }
}
