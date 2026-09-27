package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.serp.service.CompanyEntitlementService.CreatePlanRequest;
import com.serp.web.dto.CompanyProfileDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Paket Oluşturucu: platform yeni paket tanımlar (yalnızca modül seti - bkz. "Paket sadece
 * modül/fiyatlandırma için kalsın" kullanıcı direktifi), günceller, siler; kullanımdaki paket silinemez. */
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
                List.of("SALES", "FINANCE")));
        assertEquals("OZEL_TEST", created.code());
        assertEquals(List.of("SALES", "FINANCE"), created.modules());

        assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.createPlan(new CreatePlanRequest("OZEL_TEST", "Tekrar", null, List.of("SALES"))));

        Long id = newCompany();
        entitlementService.applyPlan(id, "OZEL_TEST", null);
        assertEquals(true, entitlementService.modules(id).get("SALES"));
        assertEquals(false, entitlementService.modules(id).get("INVENTORY"));

        assertThrows(BusinessRuleViolationException.class, () -> entitlementService.deletePlan("OZEL_TEST")); // kullanımda

        var updated = entitlementService.updatePlan("OZEL_TEST", new CreatePlanRequest("OZEL_TEST", "Güncel Ad", null, List.of("SALES")));
        assertEquals("Güncel Ad", updated.name());
        assertEquals(List.of("SALES"), updated.modules());
    }

    @Test
    void invalidPlanIsRejected() {
        assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.createPlan(new CreatePlanRequest("kucuk", "x", null, List.of("SALES"))));
        assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.createPlan(new CreatePlanRequest("GECERSIZ_MODUL", "x", null, List.of("YOK_MODUL"))));
    }
}
