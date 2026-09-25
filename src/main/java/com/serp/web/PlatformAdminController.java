package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.user.User;
import com.serp.repository.CompanyRepository;
import com.serp.repository.IntegrationConfigRepository;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.service.CompanyProfileService;
import com.serp.service.CompanyProvisioningService;
import com.serp.service.PermissionService;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. madde 159/160 (kullanıcı direktifi) — Çoklu Şirket FAZ 2: "Yeni Şirket Oluşturma" /
 * "Şirketler" listesi + herhangi bir şirketin profilini görüntüleme/düzenleme. Kasıtlı olarak
 * normal `role`/RBAC modülünün TAMAMEN dışında (bkz. `roles.company_id` NOT NULL - mevcut RBAC
 * bir kullanıcının BAŞKA bir şirketin varlığını bile görmesine izin vermez) - yalnızca
 * {@code users.is_platform_admin=true} işaretli kullanıcılar erişebilir (bkz. PermissionService
 * #requirePlatformAdmin). Bu bayrak JWT'de DEĞİL - her çağrıda DB'den taze okunur (V165
 * migration'da yalnızca "admin" kullanıcısı işaretlenmiştir).
 */
@RestController
@RequestMapping("/api/platform")
public class PlatformAdminController {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final IntegrationConfigRepository integrationConfigRepository;
    private final CompanyProvisioningService companyProvisioningService;
    private final CompanyProfileService companyProfileService;
    private final PermissionService permissionService;
    private final com.serp.service.UserService userService;
    private final com.serp.repository.UserCompanyMembershipRepository membershipRepository;
    private final com.serp.service.AuditLogService auditLogService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.RoleRepository roleRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.UserRoleAssignmentRepository userRoleAssignmentRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.CompanyEntitlementService entitlementService;

    public PlatformAdminController(
            CompanyRepository companyRepository,
            UserRepository userRepository,
            IntegrationConfigRepository integrationConfigRepository,
            CompanyProvisioningService companyProvisioningService,
            CompanyProfileService companyProfileService,
            PermissionService permissionService,
            com.serp.service.UserService userService,
            com.serp.repository.UserCompanyMembershipRepository membershipRepository,
            com.serp.service.AuditLogService auditLogService) {
        this.membershipRepository = membershipRepository;
        this.auditLogService = auditLogService;
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.integrationConfigRepository = integrationConfigRepository;
        this.companyProvisioningService = companyProvisioningService;
        this.companyProfileService = companyProfileService;
        this.permissionService = permissionService;
        this.userService = userService;
    }

    private void requirePlatformAdmin() {
        Long userId = CurrentUser.get().userId();
        User user = userRepository.findById(userId).orElseThrow();
        permissionService.requirePlatformAdmin(user.getIsPlatformAdmin());
    }

    /** bkz. sınıf yorumu — "Şirketler" tablosu: kullanıcının anlık görmek istediği tüm bilgiler
     * (kullanıcı sayısı, e-Dönüşüm sağlık durumu dahil) TEK istekte, N+1 olmadan. */
    @GetMapping("/companies")
    public List<CompanyProfileDto> listCompanies() {
        requirePlatformAdmin();
        return companyRepository.findAll().stream().map(this::toSummaryDto).toList();
    }

    @GetMapping("/companies/{id}")
    public CompanyProfileDto getCompany(@PathVariable Long id) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        return toSummaryDto(c);
    }

    @PutMapping("/companies/{id}")
    public CompanyProfileDto updateCompany(@PathVariable Long id, @RequestBody CompanyProfileDto request) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        companyProfileService.applyRequest(c, request);
        Company saved = companyRepository.save(c);
        return toSummaryDto(saved);
    }

    public record LifecycleRequest(String status, java.time.LocalDate trialEndsAt, String planCode, Integer maxUsers,
            String suspendedReason) {}

    /** Şirket durumu/paket: TRIAL | ACTIVE | SUSPENDED | CLOSED. Askıdaki/kapalı şirkete giriş yapılamaz; açık oturumları anında düşer. */
    @PutMapping("/companies/{id}/lifecycle")
    public CompanyProfileDto updateLifecycle(@PathVariable Long id, @RequestBody LifecycleRequest req) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        String status = req.status() == null ? c.getStatus() : req.status().trim().toUpperCase();
        if (!List.of("TRIAL", "ACTIVE", "SUSPENDED", "CLOSED").contains(status)) {
            throw new com.serp.service.BusinessRuleViolationException("Geçersiz şirket durumu: " + req.status());
        }
        if (req.maxUsers() != null && req.maxUsers() < 1) {
            throw new com.serp.service.BusinessRuleViolationException("Lisanslı kullanıcı sayısı en az 1 olmalıdır.");
        }
        String before = c.getStatus() + "/" + c.getPlanCode() + "/" + c.getMaxUsers();
        c.setStatus(status);
        c.setTrialEndsAt("TRIAL".equals(status) ? req.trialEndsAt() : null);
        c.setPlanCode(req.planCode() == null || req.planCode().isBlank() ? null : req.planCode().trim());
        c.setMaxUsers(req.maxUsers());
        c.setSuspendedReason("SUSPENDED".equals(status) || "CLOSED".equals(status) ? req.suspendedReason() : null);
        Company saved = companyRepository.save(c);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, saved.getId(), "PLATFORM_COMPANY_LIFECYCLE",
                "Platform yöneticisi şirket durumunu/paketini değiştirdi: " + before + " → " + status + "/" + saved.getPlanCode() + "/"
                        + saved.getMaxUsers(),
                "Company", saved.getId(), CurrentUser.get().userId(), null, null, "UPDATE", "PLATFORM", null, null, null);
        return toSummaryDto(saved);
    }

    /** Şirket paketi: modül → açık mı. */
    @org.springframework.web.bind.annotation.GetMapping("/companies/{id}/modules")
    public java.util.Map<String, Boolean> getModules(@PathVariable Long id) {
        requirePlatformAdmin();
        return entitlementService.modules(id);
    }

    @PutMapping("/companies/{id}/modules")
    public java.util.Map<String, Boolean> setModules(@PathVariable Long id, @RequestBody java.util.Map<String, Boolean> modules) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        entitlementService.setModules(id, modules);
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_COMPANY_MODULES",
                "Platform yöneticisi şirket modül paketini değiştirdi: " + modules, "Company", id, CurrentUser.get().userId(),
                null, null, "UPDATE", "PLATFORM", null, null, null);
        return entitlementService.modules(id);
    }

    public record AddMemberRequest(String username, com.serp.domain.user.UserRole role) {}

    /** Var olan bir kullanıcı kimliğini (ör. mali müşavir) bu şirkete üye yapar; kullanıcı sonraki girişte şirket seçicide görür. */
    @PostMapping("/companies/{id}/members")
    public CompanyProfileDto addMember(@PathVariable Long id, @RequestBody AddMemberRequest req) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        User target = userRepository.findByUsername(req.username())
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException("Kullanıcı bulunamadı: " + req.username()));
        if (req.role() == null) {
            throw new com.serp.service.BusinessRuleViolationException("Rol seçilmelidir.");
        }
        if (c.getMaxUsers() != null && membershipRepository.findByUserIdAndCompanyId(target.getId(), id).isEmpty()
                && membershipRepository.countByCompanyIdAndIsActiveTrue(id) >= c.getMaxUsers()) {
            throw new com.serp.service.BusinessRuleViolationException(
                    "Lisanslı kullanıcı sayısına (" + c.getMaxUsers() + ") ulaşıldı.");
        }
        var m = membershipRepository.findByUserIdAndCompanyId(target.getId(), id).orElseGet(() -> {
            var n = new com.serp.domain.user.UserCompanyMembership();
            n.setUserId(target.getId());
            n.setCompanyId(id);
            return n;
        });
        m.setRole(req.role());
        m.setIsActive(true);
        membershipRepository.save(m);
        // Şirketin rolleri şirkete özeldir: üyenin o şirkette izin alabilmesi için rol koduyla eşleşen şirket rolü atanır.
        roleRepository.findByCompanyIdOrderByNameAsc(id).stream()
                .filter(r -> req.role().name().equals(r.getCode()))
                .findFirst()
                .ifPresent(r -> {
                    boolean assigned = userRoleAssignmentRepository.findByUserId(target.getId()).stream()
                            .anyMatch(a -> r.getId().equals(a.getRoleId()));
                    if (!assigned) {
                        var a = new com.serp.domain.user.UserRoleAssignment();
                        a.setUserId(target.getId());
                        a.setRoleId(r.getId());
                        userRoleAssignmentRepository.save(a);
                    }
                });
        auditLogService.record(com.serp.domain.audit.AuditSeverity.WARNING, id, "PLATFORM_MEMBER_ADDED",
                "Platform yöneticisi '" + target.getUsername() + "' kullanıcısını şirkete " + req.role() + " rolüyle üye yaptı.",
                "User", target.getId(), CurrentUser.get().userId(), null, null, "CREATE", "PLATFORM", null, null, null);
        return toSummaryDto(c);
    }

    public record CreateCompanyRequest(CompanyProfileDto company, String adminFullName, String adminUsername) {}

    @PostMapping("/companies")
    public CompanyProvisioningService.ProvisionResult createCompany(@RequestBody CreateCompanyRequest request) {
        requirePlatformAdmin();
        // bkz. CompanyProvisioningService sınıf yorumu - şablon şirket şimdilik sabit id=1
        // (ilk/ana şirket); ileride birden çok şablon gerekirse parametrik hale getirilebilir.
        Long templateCompanyId = 1L;
        return companyProvisioningService.createCompany(
                templateCompanyId, request.company(), request.adminFullName(), request.adminUsername());
    }

    public record InviteLinkResponse(Long userId, String username, String fullName, String inviteToken,
            java.time.LocalDateTime inviteTokenExpiresAt) {}

    /** test.md SIS-01 - yeni şirketin ilk yöneticisinin davet bağlantısı kaybolursa ya da süresi dolarsa tek
     * kurtarma yolu: şirketin kendi kullanıcı ekranları platform yöneticisine kapalı (başka şirket), normal
     * yeniden davet ucu da çağıranın şirketine kilitli. Daveti bekleyen yönetici (yoksa daveti bekleyen ilk
     * kullanıcı) için yeni bağlantı üretir, e-postayı tekrar gönderir ve bağlantıyı döner. */
    @PostMapping("/companies/{id}/reinvite-admin")
    public InviteLinkResponse reinviteAdmin(@PathVariable Long id) {
        requirePlatformAdmin();
        companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Şirket bulunamadı: id=" + id));
        User pending = pendingInvite(id)
                .orElseThrow(() -> new com.serp.service.BusinessRuleViolationException(
                        "Bu şirkette daveti bekleyen kullanıcı yok - yönetici şifresini zaten belirlemiş."));
        User u = userService.reissueInvite(id, pending.getId());
        return new InviteLinkResponse(u.getId(), u.getUsername(), u.getFullName(), u.getInviteToken(),
                u.getInviteTokenExpiresAt());
    }

    /** Daveti bekleyen (INVITED) kullanıcılardan önce ADMIN rolündeki, yoksa en eski olan. */
    private java.util.Optional<User> pendingInvite(Long companyId) {
        return userRepository.findByCompanyId(companyId).stream()
                .filter(u -> u.getStatus() == com.serp.domain.user.UserStatus.INVITED)
                .min(java.util.Comparator
                        .comparing((User u) -> u.getRole() == com.serp.domain.user.UserRole.ADMIN ? 0 : 1)
                        .thenComparing(User::getId));
    }

    private CompanyProfileDto toSummaryDto(Company c) {
        CompanyProfileDto dto = companyProfileService.toDto(c);
        dto.setUserCount(userRepository.findByCompanyId(c.getId()).size());
        dto.setStatus(c.getStatus());
        dto.setTrialEndsAt(c.getTrialEndsAt());
        dto.setPlanCode(c.getPlanCode());
        dto.setMaxUsers(c.getMaxUsers());
        dto.setSuspendedReason(c.getSuspendedReason());
        dto.setActiveMembers((int) membershipRepository.countByCompanyIdAndIsActiveTrue(c.getId()));
        pendingInvite(c.getId()).ifPresent(u -> {
            dto.setPendingInviteUsername(u.getUsername());
            dto.setPendingInviteExpired(u.getInviteTokenExpiresAt() != null
                    && u.getInviteTokenExpiresAt().isBefore(java.time.LocalDateTime.now()));
        });
        dto.setEDonusumStatus(
                integrationConfigRepository.findByCompanyIdAndCategoryAndActiveTrue(c.getId(), IntegrationCategory.E_TRANSFORMATION)
                        .stream().findFirst().map(ic -> ic.getLastHealthStatus() == null ? "YAPILANDIRILDI" : ic.getLastHealthStatus())
                        .orElse(null));
        return dto;
    }
}
