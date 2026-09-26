package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Abonelik durum makinesi ve sağlık skoru. */
@SpringBootTest
@Transactional
class BillingLifecycleServiceTest {

    @Autowired BillingLifecycleService billing;
    @Autowired CompanyHealthService health;
    @Autowired JdbcTemplate jdbc;

    @Test
    void pauseSuspendsAndActiveReopensCompany() {
        billing.change(1L, "PAST_DUE", null);
        assertEquals("GRACE", billing.change(1L, "GRACE", 7).status());
        assertTrue(billing.info(1L).graceEndsAt() != null);

        billing.change(1L, "PAUSED", null);
        assertEquals("SUSPENDED", jdbc.queryForObject("SELECT status FROM companies WHERE id = 1", String.class));

        billing.change(1L, "ACTIVE", null);
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM companies WHERE id = 1", String.class));
    }

    @Test
    void invalidTransitionIsRejected() {
        assertThrows(BusinessRuleViolationException.class, () -> billing.change(1L, "GRACE", null)); // ACTIVE → GRACE yok
    }

    @Test
    void healthScoreIsWithinBandsAndNotesWork() {
        var h = health.health(1L);
        assertTrue(h.score() >= 0 && h.score() <= 100);
        assertEquals(3, h.factors().size());
        health.addNote(1L, "Deneme notu", null);
        assertEquals("Deneme notu", health.notes(1L).get(0).note());
    }
}
