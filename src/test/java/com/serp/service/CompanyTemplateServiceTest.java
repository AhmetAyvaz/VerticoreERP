package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Sektör şablonu: paketi ve parametreleri uygular, şirkette saklar; elle değişen parametre sapma olarak görünür. */
@SpringBootTest
@Transactional
class CompanyTemplateServiceTest {

    @Autowired CompanyTemplateService templateService;
    @Autowired CompanyEntitlementService entitlementService;

    @Test
    void applyTemplateSetsPlanParametersAndDrift() {
        templateService.apply(1L, "TOPTANCI_DISTRIBUTOR", null);

        assertEquals(true, entitlementService.modules(1L).get("WMS"));
        assertEquals(false, entitlementService.modules(1L).get("HR"));
        assertTrue(templateService.drift(1L).isEmpty());

        templateService.apply(1L, "BAKKAL_MARKET", null);
        assertEquals("BAKKAL_MARKET", templateService.template("BAKKAL_MARKET").code());
        assertEquals(false, entitlementService.modules(1L).get("WMS"));
        assertTrue(templateService.drift(1L).isEmpty());
    }

    @Test
    void unknownTemplateIsRejected() {
        assertThrows(BusinessRuleViolationException.class, () -> templateService.apply(1L, "YOK", null));
    }
}
