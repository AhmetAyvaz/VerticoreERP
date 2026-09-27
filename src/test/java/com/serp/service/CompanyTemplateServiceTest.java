package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.web.dto.CompanyProfileDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sektör şablonu: paketi ve parametreleri uygular, şirkette saklar; elle değişen parametre sapma olarak görünür.
 * Yeni oluşturulan şirkette çalışır (şirket 1 kullanılmaz - modül önbelleği 30 sn boyunca stale kalıp paylaşılan
 * geliştirme şirketini kullanan başka testleri etkileyebilir).
 */
@SpringBootTest
@Transactional
class CompanyTemplateServiceTest {

    @Autowired CompanyTemplateService templateService;
    @Autowired CompanyEntitlementService entitlementService;
    @Autowired CompanyProvisioningService provisioning;

    private Long newCompany() {
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName("Şablon Test A.Ş. " + System.nanoTime());
        return provisioning.createCompany(1L, profile, "Yönetici", "sablon" + (System.nanoTime() % 1_000_000)).company().getId();
    }

    @Test
    void applyTemplateSetsPlanParametersAndDrift() {
        Long id = newCompany();
        templateService.apply(id, "TOPTANCI_DISTRIBUTOR", null);

        assertEquals(true, entitlementService.modules(id).get("WMS"));
        assertEquals(false, entitlementService.modules(id).get("HR"));
        assertTrue(templateService.drift(id).isEmpty());

        templateService.apply(id, "BAKKAL_MARKET", null);
        assertEquals("BAKKAL_MARKET", templateService.template("BAKKAL_MARKET").code());
        assertEquals(false, entitlementService.modules(id).get("WMS"));
        assertTrue(templateService.drift(id).isEmpty());
    }

    @Test
    void unknownTemplateIsRejected() {
        assertThrows(BusinessRuleViolationException.class, () -> templateService.apply(newCompany(), "YOK", null));
    }
}
