package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.repository.CompanyRepository;
import com.serp.security.CurrentUser;
import com.serp.service.CompanyProfileService;
import com.serp.web.dto.CompanyProfileDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
 * "Gönderen Firma Bilgileri" bloğu (V42, ilk halde SALT-OKUNUR). bkz. madde 159/160 (kullanıcı
 * direktifi, Çoklu Şirket) — artık bu kapsam dışı not KALDIRILDI: {@link #updateProfile} ile
 * gerçek bir düzenleme ucu eklendi; şirketin GİB'e giden tüm kimlik/adres alanları (VKN, vergi
 * dairesi, adres bileşenleri, ÜLKE - öncesinde sendToGib'te hardcoded "Türkiye" idi) buradan
 * yönetilir. Yalnızca KENDİ şirketini (CurrentUser.companyId()) görür/düzenler - başka bir
 * şirketi görmek/düzenlemek için bkz. {@link PlatformAdminController} (yalnızca platform admin,
 * doğrulama/eşleme mantığı AYNI {@link CompanyProfileService} üzerinden paylaşılır). */
@RestController
@RequestMapping("/api/company")
public class CompanyController {

    private final CompanyRepository companyRepository;
    private final CompanyProfileService companyProfileService;

    public CompanyController(CompanyRepository companyRepository, CompanyProfileService companyProfileService) {
        this.companyRepository = companyRepository;
        this.companyProfileService = companyProfileService;
    }

    @GetMapping("/profile")
    public ResponseEntity<CompanyProfileDto> profile() {
        Long companyId = CurrentUser.get().companyId();
        return companyRepository.findById(companyId).map(companyProfileService::toDto).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/profile")
    public ResponseEntity<CompanyProfileDto> updateProfile(@RequestBody CompanyProfileDto request) {
        Long companyId = CurrentUser.get().companyId();
        Company c = companyRepository.findById(companyId).orElseThrow(
                () -> new IllegalStateException("Şirket kaydi bulunamadı: id=" + companyId));
        companyProfileService.applyRequest(c, request);
        Company saved = companyRepository.save(c);
        return ResponseEntity.ok(companyProfileService.toDto(saved));
    }
}
