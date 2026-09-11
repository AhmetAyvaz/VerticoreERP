package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.domain.user.User;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserRepository;
import com.serp.security.CurrentUser;
import com.serp.service.CompanyProvisioningService;
import com.serp.service.PermissionService;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. madde 159 (kullanıcı direktifi) — Çoklu Şirket FAZ 2: "Yeni Şirket Oluşturma" / "Şirketler"
 * listesi. Kasıtlı olarak normal `role`/RBAC modülünün TAMAMEN dışında (bkz. `roles.company_id`
 * NOT NULL - mevcut RBAC bir kullanıcının BAŞKA bir şirketin varlığını bile görmesine izin
 * vermez) - yalnızca {@code users.is_platform_admin=true} işaretli kullanıcılar erişebilir
 * (bkz. PermissionService#requirePlatformAdmin). Bu bayrak JWT'de DEĞİL - her çağrıda DB'den
 * taze okunur (V165 migration'da yalnızca "admin" kullanıcısı işaretlenmiştir).
 */
@RestController
@RequestMapping("/api/platform")
public class PlatformAdminController {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final CompanyProvisioningService companyProvisioningService;
    private final PermissionService permissionService;

    public PlatformAdminController(
            CompanyRepository companyRepository,
            UserRepository userRepository,
            CompanyProvisioningService companyProvisioningService,
            PermissionService permissionService) {
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.companyProvisioningService = companyProvisioningService;
        this.permissionService = permissionService;
    }

    private void requirePlatformAdmin() {
        Long userId = CurrentUser.get().userId();
        User user = userRepository.findById(userId).orElseThrow();
        permissionService.requirePlatformAdmin(user.getIsPlatformAdmin());
    }

    @GetMapping("/companies")
    public List<CompanyProfileDto> listCompanies() {
        requirePlatformAdmin();
        return companyRepository.findAll().stream().map(PlatformAdminController::toDto).toList();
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

    /** bkz. GÖREV - platform admin'in kendi (şu an aktif) şirketinin dışında hangi şirketlerde
     * kayıtlı olduğunu görmesi için DEĞİL (bkz. sınıf yorumu - "A seçeneği", her şirkette ayrı
     * kullanıcı) - yalnızca yeni açılan şirketin giriş bilgilerini bir kerelik göstermek için. */
    @GetMapping("/companies/{id}")
    public CompanyProfileDto getCompany(@org.springframework.web.bind.annotation.PathVariable Long id) {
        requirePlatformAdmin();
        Company c = companyRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Sirket bulunamadi: id=" + id));
        return toDto(c);
    }

    private static CompanyProfileDto toDto(Company c) {
        CompanyProfileDto dto = new CompanyProfileDto();
        dto.setId(c.getId());
        dto.setName(c.getName());
        dto.setTaxNumber(c.getTaxNumber());
        dto.setTaxOffice(c.getTaxOffice());
        dto.setAddress(c.getAddress());
        dto.setCity(c.getCity());
        dto.setDistrict(c.getDistrict());
        dto.setCountry(c.getCountry());
        dto.setPhone(c.getPhone());
        dto.setEmail(c.getEmail());
        dto.setDefaultCurrency(c.getDefaultCurrency());
        return dto;
    }
}
