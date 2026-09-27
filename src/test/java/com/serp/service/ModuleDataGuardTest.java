package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mantık hatası bulgusu: bir modül kapatıldığında şirketin o modülde zaten var olan verisi (ör. muhasebe fişleri,
 * VUK kapsamında saklama zorunluluğu olan kayıtlar) hiçbir uyarı olmadan erişilemez oluyordu. Artık veri varsa
 * `force=true` verilmeden kapatma reddedilir.
 */
@SpringBootTest
@Transactional
class ModuleDataGuardTest {

    @Autowired CompanyEntitlementService entitlementService;
    @Autowired JdbcTemplate jdbc;

    @Test
    void closingModuleWithExistingDataRequiresForce() {
        Long journalCount = jdbc.queryForObject("SELECT COUNT(*) FROM journal_entries WHERE company_id = 1", Long.class);
        assertTrue(journalCount != null && journalCount > 0, "geliştirme şirketi 1'de yevmiye fişi olmalı (ön koşul)");

        var ex = assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.setModules(1L, Map.of("ACCOUNTING", false), null));
        assertTrue(ex.getMessage().contains("kayıtlı verisi var"));
        assertEquals(true, entitlementService.modules(1L).get("ACCOUNTING")); // değişmedi

        entitlementService.setModules(1L, Map.of("ACCOUNTING", false), null, true); // force ile geçer
        assertEquals(false, entitlementService.modules(1L).get("ACCOUNTING"));
    }

    @Test
    void moduleWithoutSignatureTableOrDataReportsZero() {
        assertEquals(0L, entitlementService.dataCountInModule(1L, "PRICING_UNKNOWN")); // tanımsız modül anahtarı = 0 (güvenli varsayılan)
    }
}
