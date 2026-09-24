package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.service.edefter.EdefterDeadlineRuleProvider;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Beklenen tarihler NES 2026 kurumlar vergisi berat takviminden (hafta sonu -> ilk iş günü). */
@SpringBootTest
@Transactional
class EdefterDeadlineRuleProviderTest {

    private static final LocalDate FY_END = LocalDate.of(2026, 12, 31);

    @Autowired EdefterDeadlineRuleProvider provider;

    private LocalDate corp(UploadPreference pref, int month) {
        LocalDate end = LocalDate.of(2026, month, 1).withDayOfMonth(LocalDate.of(2026, month, 1).lengthOfMonth());
        return provider.compute(1L, "CORPORATE", pref, end, FY_END).deadline();
    }

    @Test
    void corporateMonthly() {
        assertThat(corp(UploadPreference.MONTHLY, 4)).isEqualTo(LocalDate.of(2026, 8, 14));
        assertThat(corp(UploadPreference.MONTHLY, 7)).isEqualTo(LocalDate.of(2026, 11, 16)); // 14.11 Cumartesi
        assertThat(corp(UploadPreference.MONTHLY, 10)).isEqualTo(LocalDate.of(2027, 2, 15)); // 14.02 Pazar
        assertThat(corp(UploadPreference.MONTHLY, 12)).isEqualTo(LocalDate.of(2027, 5, 14)); // hesap dönemi sonu
    }

    @Test
    void corporateQuarterly() {
        assertThat(corp(UploadPreference.TAX_PERIOD_BASED, 5)).isEqualTo(LocalDate.of(2026, 9, 14));
        assertThat(corp(UploadPreference.TAX_PERIOD_BASED, 9)).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(corp(UploadPreference.TAX_PERIOD_BASED, 11)).isEqualTo(LocalDate.of(2027, 5, 14));
    }

    @Test
    void individualUsesDay10AndYearEndApril() {
        var d = provider.compute(1L, "INDIVIDUAL", UploadPreference.MONTHLY, LocalDate.of(2026, 12, 31), FY_END);
        assertThat(d.deadline()).isEqualTo(LocalDate.of(2027, 4, 12)); // 10.04 Cumartesi
        d = provider.compute(1L, "INDIVIDUAL", UploadPreference.MONTHLY, LocalDate.of(2026, 4, 30), FY_END);
        assertThat(d.deadline()).isEqualTo(LocalDate.of(2026, 8, 10));
    }

    @Test
    void circularOverrideReplacesComputedDeadlineOnlyInsideItsRange() throws Exception {
        var formula = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "{\"overrides\":[{\"fromPeriodEnd\":\"2026-01-31\",\"toPeriodEnd\":\"2026-03-31\",\"deadline\":\"2026-09-30\"}]}");
        LocalDate computed = LocalDate.of(2026, 6, 14);
        assertThat(EdefterDeadlineRuleProvider.applyOverride(formula, LocalDate.of(2026, 2, 28), computed)).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(EdefterDeadlineRuleProvider.applyOverride(formula, LocalDate.of(2026, 4, 30), computed)).isEqualTo(computed);
    }
}
