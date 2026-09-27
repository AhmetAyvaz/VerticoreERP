package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.serp.web.dto.CompanyProfileDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Yeni şirket kurulumu: VKN/TCKN format doğrulaması ve mükerrer VKN reddi (bkz. onboarding sihirbazı adım 1). */
@SpringBootTest
@Transactional
class CompanyProvisioningValidationTest {

    @Autowired CompanyProvisioningService provisioning;

    private CompanyProfileDto profile(String name, String taxNumber) {
        CompanyProfileDto p = new CompanyProfileDto();
        p.setName(name);
        p.setTaxNumber(taxNumber);
        return p;
    }

    @Test
    void invalidTaxNumberLengthIsRejected() {
        assertThrows(BusinessRuleViolationException.class,
                () -> provisioning.createCompany(1L, profile("Test A.Ş.", "123"), "Yönetici", "vkntest" + System.nanoTime()));
    }

    @Test
    void duplicateTaxNumberIsRejected() {
        String tax = String.format("9%09d", System.nanoTime() % 1_000_000_000L);
        provisioning.createCompany(1L, profile("Birinci A.Ş.", tax), "Yönetici", "dup1" + (System.nanoTime() % 1_000_000));
        assertThrows(BusinessRuleViolationException.class,
                () -> provisioning.createCompany(1L, profile("İkinci A.Ş.", tax), "Yönetici", "dup2" + (System.nanoTime() % 1_000_000)));
    }
}
