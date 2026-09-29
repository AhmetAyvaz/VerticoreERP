package com.serp.service;

import com.serp.domain.company.Company;
import com.serp.web.dto.CompanyProfileDto;
import org.springframework.stereotype.Service;

/**
 * bkz. madde 160 devam (kullanıcı direktifi) — "Şirketler" tablosundan istendiğinde herhangi bir
 * şirketin profilini ziyaret/düzenleme ihtiyacı: {@link com.serp.web.CompanyController} (kendi
 * şirketi) VE {@link com.serp.web.PlatformAdminController} (platform admin - herhangi bir şirket)
 * AYNI doğrulama/eşleme mantığını paylaşır - iki yerde kopyalanmak yerine burada tek merkezde.
 */
@Service
public class CompanyProfileService {

    /** bkz. CustomerController#assertValidTaxIdentity ile AYNI MOD-11/VKN sağlama doğrulaması. */
    public void assertValidTaxIdentity(String taxNumber) {
        if (taxNumber == null || taxNumber.isBlank()) {
            return;
        }
        String t = taxNumber.trim();
        if ((t.matches("\\d{10}") || t.matches("\\d{11}")) && !TcknValidator.isValidTcknOrVkn(t)) {
            throw new BusinessRuleViolationException(
                    "Geçersiz VKN: " + t + " (sağlama/kontrol hanesi hatalı).");
        }
    }

    public void applyRequest(Company c, CompanyProfileDto request) {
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
        c.setBuildingNumber(blank(request.getBuildingNumber()));
        c.setNaceCode(blank(request.getNaceCode()));
        if (request.getLegalType() != null && !request.getLegalType().isBlank()) {
            c.setLegalType(request.getLegalType().trim());
        }
        c.setKepAddress(blank(request.getKepAddress()));
        if (request.getHasMaliMuhur() != null) {
            c.setHasMaliMuhur(request.getHasMaliMuhur());
        }
        c.setAccountantName(blank(request.getAccountantName()));
        c.setAccountantEngagement(blank(request.getAccountantEngagement()));
        c.setAccountantPhone(blank(request.getAccountantPhone()));
        c.setAccountantEmail(blank(request.getAccountantEmail()));
        c.setAccountantBuildingNo(blank(request.getAccountantBuildingNo()));
        c.setAccountantStreet(blank(request.getAccountantStreet()));
        c.setAccountantCity(blank(request.getAccountantCity()));
        c.setAccountantZip(blank(request.getAccountantZip()));
        c.setAccountantCountry(blank(request.getAccountantCountry()));
        c.setMersisNo(blank(request.getMersisNo()));
        c.setTradeRegistryNo(blank(request.getTradeRegistryNo()));
        c.setIban(blank(request.getIban()));
        c.setDefaultCurrency(request.getDefaultCurrency() == null || request.getDefaultCurrency().isBlank()
                ? "TRY" : request.getDefaultCurrency().trim());
        if (request.getLogoDataUri() != null) {
            c.setLogoDataUri(request.getLogoDataUri().isBlank() ? null : request.getLogoDataUri());
        }
    }

    public CompanyProfileDto toDto(Company c) {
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
        dto.setBuildingNumber(c.getBuildingNumber());
        dto.setNaceCode(c.getNaceCode());
        dto.setLegalType(c.getLegalType());
        dto.setKepAddress(c.getKepAddress());
        dto.setHasMaliMuhur(c.getHasMaliMuhur());
        dto.setAccountantName(c.getAccountantName());
        dto.setAccountantEngagement(c.getAccountantEngagement());
        dto.setAccountantPhone(c.getAccountantPhone());
        dto.setAccountantEmail(c.getAccountantEmail());
        dto.setAccountantBuildingNo(c.getAccountantBuildingNo());
        dto.setAccountantStreet(c.getAccountantStreet());
        dto.setAccountantCity(c.getAccountantCity());
        dto.setAccountantZip(c.getAccountantZip());
        dto.setAccountantCountry(c.getAccountantCountry());
        dto.setMersisNo(c.getMersisNo());
        dto.setTradeRegistryNo(c.getTradeRegistryNo());
        dto.setLogoDataUri(c.getLogoDataUri());
        dto.setIban(c.getIban());
        dto.setCity(c.getCity());
        dto.setDistrict(c.getDistrict());
        dto.setPostalCode(c.getPostalCode());
        dto.setDefaultCurrency(c.getDefaultCurrency());
        dto.setCountry(c.getCountry());
        dto.setCreatedAt(c.getCreatedAt());
        return dto;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
