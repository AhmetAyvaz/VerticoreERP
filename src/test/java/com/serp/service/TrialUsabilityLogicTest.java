package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.domain.company.Company;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * Mantık hatası bulgusu: TRIAL durumunda bitiş tarihi boş bırakılırsa (null) şirket eskiden SINIRSIZ deneme
 * sayılıyordu (usable() true dönüyordu). Artık bitiş tarihi olmayan TRIAL süresi dolmuş sayılır (güvenli varsayılan).
 */
class TrialUsabilityLogicTest {

    @Test
    void trialWithoutEndDateIsNotUsable() {
        Company c = new Company();
        c.setStatus("TRIAL");
        c.setTrialEndsAt(null);
        assertFalse(c.usable());
    }

    @Test
    void trialWithFutureEndDateIsUsable() {
        Company c = new Company();
        c.setStatus("TRIAL");
        c.setTrialEndsAt(LocalDate.now().plusDays(5));
        assertTrue(c.usable());
    }

    @Test
    void trialWithPastEndDateIsNotUsable() {
        Company c = new Company();
        c.setStatus("TRIAL");
        c.setTrialEndsAt(LocalDate.now().minusDays(1));
        assertFalse(c.usable());
    }
}
