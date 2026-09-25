package com.serp.service;

import com.serp.domain.user.Role;
import com.serp.domain.user.User;
import com.serp.domain.user.UserPermissionOverride;
import com.serp.domain.user.UserRole;
import com.serp.domain.user.UserRoleAssignment;
import com.serp.domain.user.UserStatus;
import com.serp.repository.RoleRepository;
import com.serp.repository.UserPermissionOverrideRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import com.serp.web.dto.UserDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A - Kullanıcı Listesi ve Davet/Ekleme Yönetimi'nin iş mantığı.
 *
 * <p><b>"E-posta ile Davet Et" akışı:</b> davet token'ı/bağlantısı GERÇEKTEN üretilir
 * (kriptografik olarak rastgele, süresi dolan) VE (bkz. "PARAMETRİK SMTP E-MAİL VE SMS
 * AYARLARI MODÜLÜ" talimatı bölüm 3) SMTP ayarları yapılandırılmışsa {@link EmailService} ile
 * GERÇEKTEN e-postayla gönderilir; ayrıca UserController#invite yanıtında bağlantı YİNE de
 * admin'e gösterilir/kopyalanabilir (SMTP yapılandırılmamışsa veya gönderim başarısız olursa
 * admin'in elle iletebilmesi için bir yedek yol - sessizce kaybolmaz).
 */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final UserPermissionOverrideRepository userPermissionOverrideRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyService passwordPolicyService;
    private final EmailService emailService;
    private final EmailTemplateService emailTemplateService;
    private final SystemParameterService systemParameterService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.UserCompanyMembershipRepository membershipRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.repository.CompanyRepository companyRepository;

    public UserService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleAssignmentRepository userRoleAssignmentRepository,
            UserPermissionOverrideRepository userPermissionOverrideRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicyService passwordPolicyService,
            EmailService emailService,
            EmailTemplateService emailTemplateService,
            SystemParameterService systemParameterService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleAssignmentRepository = userRoleAssignmentRepository;
        this.userPermissionOverrideRepository = userPermissionOverrideRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyService = passwordPolicyService;
        this.emailService = emailService;
        this.emailTemplateService = emailTemplateService;
        this.systemParameterService = systemParameterService;
    }

    @Transactional(readOnly = true)
    public List<UserDto> list(Long companyId) {
        // Çoklu şirket: ev şirketi bu olan kullanıcılar + bu şirkete üye olan (başka şirketten gelen) kullanıcılar.
        java.util.LinkedHashMap<Long, User> byId = new java.util.LinkedHashMap<>();
        userRepository.findByCompanyId(companyId).forEach(u -> byId.put(u.getId(), u));
        membershipRepository.findByCompanyId(companyId).forEach(m ->
                userRepository.findById(m.getUserId()).ifPresent(u -> byId.putIfAbsent(u.getId(), u)));
        return byId.values().stream().map(this::toDto).toList();
    }

    /** Şirketin lisans limiti (max_users) doluysa yeni kullanıcı eklenemez; null = sınırsız. */
    private void assertUserQuota(Long companyId) {
        companyRepository.findById(companyId).map(com.serp.domain.company.Company::getMaxUsers).ifPresent(max -> {
            if (membershipRepository.countByCompanyIdAndIsActiveTrue(companyId) >= max) {
                throw new BusinessRuleViolationException(
                        "Lisanslı kullanıcı sayısına (" + max + ") ulaşıldı; yeni kullanıcı eklemek için paketinizi yükseltin.");
            }
        });
    }

    /** Kullanıcı kimliğini şirkete üye yapar (yoksa ekler); rol şirket bazlıdır. */
    void ensureMembership(Long userId, Long companyId, com.serp.domain.user.UserRole role) {
        var m = membershipRepository.findByUserIdAndCompanyId(userId, companyId).orElseGet(() -> {
            var n = new com.serp.domain.user.UserCompanyMembership();
            n.setUserId(userId);
            n.setCompanyId(companyId);
            return n;
        });
        m.setRole(role);
        m.setIsActive(true);
        membershipRepository.save(m);
    }

    /** GÖREV bölüm 9.A "1. E-posta ile Davet Et" - kullanıcı INVITED durumunda, şifresiz
     * oluşturulur; dönen `inviteToken` frontend'de tam bağlantıya (`/accept-invite?token=...`)
     * çevrilip admin'e gösterilir. */
    @Transactional
    public UserDto invite(Long companyId, UserDto req) {
        requireAtLeastOneRole(req.getRoleIds());
        assertUserQuota(companyId);
        User user = new User();
        user.setCompanyId(companyId);
        applyProfileFields(user, req);
        user.setRole(primaryLegacyRole(req.getRoleIds()));
        user.setStatus(UserStatus.INVITED);
        user.setIsActive(true);
        user.setMustChangePassword(true);
        user.setInviteToken(UUID.randomUUID().toString());
        user.setInviteTokenExpiresAt(LocalDateTime.now().plusDays(
                systemParameterService.getInteger(user.getCompanyId(), "SEC_INVITE_EXPIRY_DAYS", 7)));
        user.setCreatedAt(LocalDateTime.now());
        user = userRepository.save(user);
        assignRoles(user.getId(), req.getRoleIds());
        ensureMembership(user.getId(), companyId, user.getRole());
        sendInviteEmail(user);
        return toDto(userRepository.findById(user.getId()).orElseThrow());
    }

    /** Daveti bekleyen (INVITED) kullanıcıya YENİ bir davet bağlantısı üretir (eski bağlantı geçersiz olur,
     * süre 7 gün yeniden başlar) ve davet e-postasını tekrar gönderir. Şifresini zaten belirlemiş (ACTIVE) bir
     * kullanıcıya davet üretilmez - onun için "şifre sıfırlama" akışı kullanılır. */
    @Transactional
    public User reissueInvite(Long companyId, Long userId) {
        User user = userRepository.findById(userId)
                .filter(u -> companyId.equals(u.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Kullanıcı bulunamadı: id=" + userId));
        if (user.getStatus() != UserStatus.INVITED) {
            throw new BusinessRuleViolationException("'" + user.getUsername() + "' daveti zaten kabul etmiş (durum: "
                    + user.getStatus() + ") - yeni davet bağlantısı üretilmez.");
        }
        user.setInviteToken(UUID.randomUUID().toString());
        user.setInviteTokenExpiresAt(LocalDateTime.now().plusDays(
                systemParameterService.getInteger(user.getCompanyId(), "SEC_INVITE_EXPIRY_DAYS", 7)));
        user = userRepository.save(user);
        sendInviteEmail(user);
        return user;
    }

    /** bkz. sınıf yorumu - SMTP yapılandırılmamışsa veya gönderim başarısız olursa sessizce
     * yutulur (davet kaydı zaten oluşturuldu, admin bağlantıyı panelden kopyalayıp iletebilir -
     * bkz. UserController#invite). */
    private void sendInviteEmail(User user) {
        String baseUrl = systemParameterService.getString(user.getCompanyId(), "APP_PUBLIC_BASE_URL", "");
        String link = baseUrl.isBlank()
                ? null
                : (baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl) + "/accept-invite?token=" + user.getInviteToken();
        String defaultBody = "<p>Merhaba " + (user.getFullName() == null ? "" : user.getFullName()) + ",</p>"
                + "<p>VertiCore SERP sistemine davet edildiniz. Hesabınız için bir şifre belirlemek üzere aşağıdaki bağlantıyı kullanın:</p>"
                + (link != null
                        ? "<p><a href=\"" + link + "\">" + link + "</a></p>"
                        : "<p>Davet kodunuz: <strong>" + user.getInviteToken() + "</strong></p>")
                + "<p>Bu bağlantı " + systemParameterService.getInteger(user.getCompanyId(), "SEC_INVITE_EXPIRY_DAYS", 7) + " gün geçerlidir.</p>";
        // bkz. PROGRESS madde 125 bölüm 3 - kayıtlı+aktif USER_INVITE şablonu varsa onu kullan.
        var rendered = emailTemplateService.render(user.getCompanyId(), "USER_INVITE", java.util.Map.of(
                "kullanici_adi", user.getFullName() == null ? user.getUsername() : user.getFullName(),
                "davet_link", link == null ? user.getInviteToken() : link,
                "sirket_adi", emailTemplateService.companyName(user.getCompanyId())));
        emailService.send(
                user.getCompanyId(),
                user.getUsername(),
                rendered != null ? rendered.subject() : "VertiCore SERP - Hesap Daveti",
                rendered != null ? rendered.html() : defaultBody,
                null, null, null, "USER_INVITE", null);
    }

    /** GÖREV bölüm 9.A "2. Manuel Şifre Tanımla". */
    @Transactional
    public UserDto createWithTempPassword(Long companyId, UserDto req) {
        requireAtLeastOneRole(req.getRoleIds());
        assertUserQuota(companyId);
        List<String> violations = passwordPolicyService.validate(companyId, req.getPassword());
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", violations));
        }
        User user = new User();
        user.setCompanyId(companyId);
        applyProfileFields(user, req);
        user.setRole(primaryLegacyRole(req.getRoleIds()));
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setStatus(UserStatus.ACTIVE);
        user.setIsActive(true);
        user.setMustChangePassword(Boolean.TRUE.equals(req.getMustChangePassword()));
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setCreatedAt(LocalDateTime.now());
        user = userRepository.save(user);
        assignRoles(user.getId(), req.getRoleIds());
        ensureMembership(user.getId(), companyId, user.getRole());
        return toDto(userRepository.findById(user.getId()).orElseThrow());
    }

    @Transactional
    public UserDto update(Long companyId, Long id, UserDto req) {
        User user = userRepository
                .findById(id)
                .filter(u -> companyId.equals(u.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Kullanıcı bulunamadı"));
        applyProfileFields(user, req);
        if (req.getRoleIds() != null) {
            requireAtLeastOneRole(req.getRoleIds());
            user.setRole(primaryLegacyRole(req.getRoleIds()));
            assignRoles(id, req.getRoleIds());
            ensureMembership(id, companyId, user.getRole());
        }
        if (req.getPermissionOverrides() != null) {
            userPermissionOverrideRepository.deleteByUserId(id);
            userPermissionOverrideRepository.flush(); // bkz. assignRoles - silme, yeniden eklemeden önce yazılmalı
            for (Map.Entry<String, Boolean> entry : req.getPermissionOverrides().entrySet()) {
                // bkz. UserController - anahtar burada permission KEY değil id'dir (frontend
                // önce /api/permissions'tan key->id eşlemesini çözer, id string'e çevrilip yollar).
                UserPermissionOverride override = new UserPermissionOverride();
                override.setUserId(id);
                override.setPermissionId(Long.valueOf(entry.getKey()));
                override.setGranted(entry.getValue());
                userPermissionOverrideRepository.save(override);
            }
        }
        return toDto(userRepository.save(user));
    }

    private void applyProfileFields(User user, UserDto req) {
        if (req.getUsername() != null) user.setUsername(req.getUsername());
        if (req.getFullName() != null) user.setFullName(req.getFullName());
        if (req.getPhone() != null) user.setPhone(req.getPhone());
        if (req.getTitle() != null) user.setTitle(req.getTitle());
        if (req.getDepartment() != null) user.setDepartment(req.getDepartment());
        if (req.getAvatarDataUrl() != null) user.setAvatarDataUrl(req.getAvatarDataUrl());
    }

    /** bkz. test.md BUG-0004 - rolsüz kullanıcı, giriş yapabilse de `RbacGuardInterceptor`
     * tüm çekirdek modüllerde 403 döner (eski `role_module_permissions` enum-rol yolu bu
     * modüller için boş; tek çalışan yol atanmış bir RBAC `roles` satırı). Bu yüzden en az bir
     * rol ZORUNLU (oluşturma/davet + rol listesi verilen güncelleme). */
    static void requireAtLeastOneRole(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            throw new IllegalArgumentException(
                    "Kullanıcıya en az bir rol atanmalıdır (rolsüz kullanıcı hiçbir modüle erişemez).");
        }
    }

    private void assignRoles(Long userId, List<Long> roleIds) {
        userRoleAssignmentRepository.deleteByUserId(userId);
        // Hibernate flush'ta INSERT'ler DELETE'lerden önce çalışır; aynı rol yeniden atanınca (user_id, role_id) tekil
        // kısıtı çakışıyor, kullanıcıyı rolünü değiştirmeden kaydetmek "Veri bütünlüğü ihlali" veriyordu.
        userRoleAssignmentRepository.flush();
        if (roleIds == null) return;
        for (Long roleId : roleIds) {
            UserRoleAssignment assignment = new UserRoleAssignment();
            assignment.setUserId(userId);
            assignment.setRoleId(roleId);
            userRoleAssignmentRepository.save(assignment);
        }
    }

    /** bkz. UserDto sınıf yorumu - eski, tekil {@code UserRole} enum alanı hâlâ dolu tutulur. Atanan roller
     * arasında SİSTEM rolü (is_system, kodu enum'la aynı) varsa en yetkilisi (ADMIN &gt; MANAGER &gt; diğerleri, enum
     * sırası) yazılır; yalnızca özel rol(ler) atanmışsa {@link UserRole#STANDARD}. Eskiden ilk rol eşleşmezse
     * sessizce SATIS_PERSONELI yazılıyordu (test.md SIS-04 - admin'in seçmediği yetkiler). Özel rolün kodu enum'la
     * çakışsa bile (kullanıcı adlandırması) eşlenmez - yalnızca sistem rolleri. */
    UserRole primaryLegacyRole(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return UserRole.STANDARD;
        }
        return roleRepository.findAllById(roleIds).stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsSystem()))
                .map(r -> java.util.Arrays.stream(UserRole.values())
                        .filter(e -> e != UserRole.STANDARD && e.name().equals(r.getCode()))
                        .findFirst().orElse(null))
                .filter(java.util.Objects::nonNull)
                .min(java.util.Comparator.naturalOrder())
                .orElse(UserRole.STANDARD);
    }

    public UserDto toDto(User user) {
        UserDto dto = new UserDto();
        dto.setId(user.getId());
        dto.setCompanyId(user.getCompanyId());
        dto.setUsername(user.getUsername());
        dto.setFullName(user.getFullName());
        dto.setPhone(user.getPhone());
        dto.setTitle(user.getTitle());
        dto.setDepartment(user.getDepartment());
        dto.setAvatarDataUrl(user.getAvatarDataUrl());
        dto.setRole(user.getRole() == null ? null : user.getRole().name());
        dto.setIsActive(user.getIsActive());
        dto.setStatus(user.getStatus() == null ? null : user.getStatus().name());
        dto.setTotpEnabled(user.getTotpEnabled());
        dto.setLastLoginAt(user.getLastLoginAt());
        dto.setLastLoginIp(user.getLastLoginIp());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setMustChangePassword(user.getMustChangePassword());
        dto.setIsPlatformAdmin(user.getIsPlatformAdmin());

        List<UserRoleAssignment> assignments = userRoleAssignmentRepository.findByUserId(user.getId());
        List<Long> roleIds = assignments.stream().map(UserRoleAssignment::getRoleId).toList();
        dto.setRoleIds(roleIds);
        dto.setRoleNames(roleIds.stream().map(rid -> roleRepository.findById(rid).map(Role::getName).orElse(null)).filter(java.util.Objects::nonNull).toList());

        Map<String, Boolean> overrides = new java.util.LinkedHashMap<>();
        for (UserPermissionOverride o : userPermissionOverrideRepository.findByUserId(user.getId())) {
            overrides.put(String.valueOf(o.getPermissionId()), o.getGranted());
        }
        dto.setPermissionOverrides(overrides);
        return dto;
    }
}
