package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Durum & Paket" sekmesinden şirket durumu (companies.status) doğrudan değiştirildiğinde abonelik durumu
 * (billing_status) da senkron kalmalı - iki ayrı durum makinesi birbirinden bağımsız kalıp çelişmesin (bkz. denetim
 * bulgusu: platform kullanıcısı bir sekmeden "Aktif" seçip diğer sekmedeki abonelik durumunu askıda unutabilirdi).
 */
@SpringBootTest
@Transactional
class LifecycleBillingSyncTest {

    @Autowired BillingLifecycleService billing;
    @Autowired JdbcTemplate jdbc;

    @Test
    void suspendingViaStatusTabAlsoPausesBilling() {
        billing.syncFromLifecycleStatus(1L, "SUSPENDED");
        assertEquals("PAUSED", billing.info(1L).status());

        billing.syncFromLifecycleStatus(1L, "ACTIVE");
        assertEquals("ACTIVE", billing.info(1L).status());
    }

    @Test
    void closingViaStatusTabAlsoCancelsBilling() {
        billing.syncFromLifecycleStatus(1L, "CLOSED");
        assertEquals("CANCELLED", billing.info(1L).status());
    }
}
