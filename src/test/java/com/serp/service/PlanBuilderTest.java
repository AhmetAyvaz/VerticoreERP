package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.service.CompanyEntitlementService.CreatePlanRequest;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Paket Oluşturucu: platform yeni paket tanımlar (modül + varsayılan parametre), günceller, siler; kullanımdaki paket silinemez. */
@SpringBootTest
@Transactional
class PlanBuilderTest {

    @Autowired CompanyEntitlementService entitlementService;
    @Autowired CompanyProvisioningService provisioning;

    private Long newCompany() {
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName("Paket Builder Test A.Ş. " + System.nanoTime());
        return provisioning.createCompany(1L, profile, "Yönetici", "planb" + (System.nanoTime() % 1_000_000)).company().getId();
    }

    @Test
    void createUpdateApplyAndDeletePlan() {
        var created = entitlementService.createPlan(new CreatePlanRequest("OZEL_TEST", "Özel Test Paketi", "açıklama",
                List.of("SALES", "FINANCE"), Map.of("SALES_INV_DEFAULT_DUE_DAYS", "45"), List.of()));
        assertEquals("OZEL_TEST", created.code());
        assertEquals("45", created.parameters().get("SALES_INV_DEFAULT_DUE_DAYS"));

        assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.createPlan(new CreatePlanRequest("OZEL_TEST", "Tekrar", null, List.of("SALES"), Map.of(), List.of())));

        Long id = newCompany();
        entitlementService.applyPlan(id, "OZEL_TEST", null);
        assertEquals(true, entitlementService.modules(id).get("SALES"));
        assertEquals(false, entitlementService.modules(id).get("INVENTORY"));

        assertThrows(BusinessRuleViolationException.class, () -> entitlementService.deletePlan("OZEL_TEST")); // kullanımda

        var updated = entitlementService.updatePlan("OZEL_TEST", new CreatePlanRequest("OZEL_TEST", "Güncel Ad", null, List.of("SALES"), Map.of(), List.of()));
        assertEquals("Güncel Ad", updated.name());
        assertTrue(updated.parameters().isEmpty());
    }

    @Test
    void invalidPlanIsRejected() {
        assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.createPlan(new CreatePlanRequest("kucuk", "x", null, List.of("SALES"), Map.of(), List.of())));
        assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.createPlan(new CreatePlanRequest("GECERSIZ_MODUL", "x", null, List.of("YOK_MODUL"), Map.of(), List.of())));
    }
}
