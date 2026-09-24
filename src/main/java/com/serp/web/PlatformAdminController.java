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

    public PlatformAdminController(
            CompanyRepository companyRepository,
            UserRepository userRepository,
            IntegrationConfigRepository integrationConfigRepository,
            CompanyProvisioningService companyProvisioningService,
            CompanyProfileService companyProfileService,
            PermissionService permissionService,
            com.serp.service.UserService userService) {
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
