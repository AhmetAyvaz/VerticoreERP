package com.serp.web;

import com.serp.domain.company.Company;
import com.serp.repository.CompanyRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.CompanyProfileDto;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
 * "Gönderen Firma Bilgileri" bloğunu doldurmak için salt-okunur bir uç nokta (V42). Bu şirket
 * profilini DÜZENLEYEN bir Kurulum ekranı bu görevin kapsamı dışıdır (bkz. PROGRESS.md kapsam
 * notu) - alanlar V42 migration'ında örnek/demo değerlerle seed edilir. */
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
        return dto;
    }
}
