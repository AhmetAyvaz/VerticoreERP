package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.repository.CompanyRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.TcknValidator;
import com.serp.web.dto.CompanyProfileDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
 * "Gönderen Firma Bilgileri" bloğu (V42, ilk halde SALT-OKUNUR). bkz. madde 159 (kullanıcı
 * direktifi, Çoklu Şirket FAZ 1) — artık bu kapsam dışı not KALDIRILDI: {@link #updateProfile}
 * ile gerçek bir düzenleme ucu eklendi; şirketin GİB'e giden tüm kimlik/adres alanları
 * (VKN, vergi dairesi, adres bileşenleri, ÜLKE - öncesinde sendToGib'te hardcoded "Türkiye"
 * idi, bkz. SalesInvoiceService/PurchaseInvoiceService/DeliveryNoteService) buradan yönetilir. */
@RestController
@RequestMapping("/api/company")
public class CompanyController {

    private final CompanyRepository companyRepository;

    public CompanyController(CompanyRepository companyRepository) {
        this.companyRepository = companyRepository;
    }

    @GetMapping("/profile")
    public ResponseEntity<CompanyProfileDto> profile() {
        Long companyId = CurrentUser.get().companyId();
        return companyRepository.findById(companyId).map(CompanyController::toDto).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /** bkz. sınıf yorumu — madde 159 FAZ 1. Yalnızca kendi şirketini (CurrentUser.companyId())
     * düzenleyebilir; başka bir şirketin id'sini payload'da göndermek bir şey değiştirmez. */
    @PutMapping("/profile")
    public ResponseEntity<CompanyProfileDto> updateProfile(@RequestBody CompanyProfileDto request) {
        Long companyId = CurrentUser.get().companyId();
        Company c = companyRepository.findById(companyId).orElseThrow(
                () -> new IllegalStateException("Sirket kaydi bulunamadi: id=" + companyId));
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessRuleViolationException("Şirket unvanı boş olamaz.");
        }
        assertValidTaxIdentity(request.getTaxNumber());
        c.setName(request.getName().trim());
        c.setTaxNumber(blank(request.getTaxNumber()));
        c.setTaxOffice(blank(request.getTaxOffice()));
        c.setAddress(blank(request.getAddress()));
        c.setCity(blank(request.getCity()));
        c.setDistrict(blank(request.getDistrict()));
        c.setPostalCode(blank(request.getPostalCode()));
        c.setCountry(request.getCountry() == null || request.getCountry().isBlank() ? "Türkiye" : request.getCountry().trim());
        c.setPhone(blank(request.getPhone()));
        c.setFax(blank(request.getFax()));
        c.setEmail(blank(request.getEmail()));
        c.setWebsite(blank(request.getWebsite()));
        c.setMersisNo(blank(request.getMersisNo()));
        c.setTradeRegistryNo(blank(request.getTradeRegistryNo()));
        c.setIban(blank(request.getIban()));
        c.setDefaultCurrency(request.getDefaultCurrency() == null || request.getDefaultCurrency().isBlank()
                ? "TRY" : request.getDefaultCurrency().trim());
        if (request.getLogoDataUri() != null) {
            c.setLogoDataUri(request.getLogoDataUri().isBlank() ? null : request.getLogoDataUri());
        }
        Company saved = companyRepository.save(c);
        return ResponseEntity.ok(toDto(saved));
    }

    /** bkz. CustomerController#assertValidTaxIdentity ile AYNI MOD-11/VKN sağlama doğrulaması -
     * bkz. GIB_GONDERIM_DENETIM_RAPORU.md BULGA-4 (şirketin KENDİ VKN'si de GİB'e giden HER
     * belgenin AccountingSupplierParty'sine yazılıyor, aynı titizlik burada da gerekli). */
    private static void assertValidTaxIdentity(String taxNumber) {
        if (taxNumber == null || taxNumber.isBlank()) {
            return;
        }
        String t = taxNumber.trim();
        if ((t.matches("\\d{10}") || t.matches("\\d{11}")) && !TcknValidator.isValidTcknOrVkn(t)) {
            throw new BusinessRuleViolationException(
                    "Geçersiz VKN: " + t + " (sağlama/kontrol hanesi hatalı).");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static CompanyProfileDto toDto(Company c) {
        CompanyProfileDto dto = new CompanyProfileDto();
        dto.setId(c.getId());
        dto.setName(c.getName());
        dto.setTaxNumber(c.getTaxNumber());
        dto.setTaxOffice(c.getTaxOffice());
        dto.setAddress(c.getAddress());
        dto.setPhone(c.getPhone());
        dto.setFax(c.getFax());
        dto.setEmail(c.getEmail());
        dto.setWebsite(c.getWebsite());
        dto.setMersisNo(c.getMersisNo());
        dto.setTradeRegistryNo(c.getTradeRegistryNo());
        dto.setLogoDataUri(c.getLogoDataUri());
        dto.setIban(c.getIban());
        dto.setCity(c.getCity());
        dto.setDistrict(c.getDistrict());
        dto.setPostalCode(c.getPostalCode());
        dto.setDefaultCurrency(c.getDefaultCurrency());
        dto.setCountry(c.getCountry());
        return dto;
    }
}
