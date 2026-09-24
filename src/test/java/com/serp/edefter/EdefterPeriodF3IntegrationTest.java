package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.SignatureMethod;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterPeriodService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 3 - e-Defter dönem modeli (spec §3-6).
 *
 * <p>KAPSAM: 12 AYLIK dönem üretimi (QUARTERLY YOK); upload_preference ayrı kavram;
 * tercih değişikliği penceresi (kural-güdümlü, hard-code YOK) + kilit engeli (spec §3.3);
 * deadline hesabı (DEADLINE_FORMULA kuralından); rollup yeniden hesabı; muhasebe kapanış
 * durumunun TÜRETİLMESİ (e-Defter kilidinden AYRI, spec §6).
 */
@SpringBootTest
@Transactional
class EdefterPeriodF3IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    private FiscalYear fiscalYear(int year, FiscalYearStatus status) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(status);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        return fiscalYearRepository.saveAndFlush(fy);
    }

    // ═══════════════════════════════════════════════════════════════════════

    @Test
    void enableEdefter_generatesTwelveMonthlyPeriods_withDeadlines() {
        FiscalYear fy = fiscalYear(2030, FiscalYearStatus.OPEN);

        List<EdefterPeriod> periods = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), LocalDate.of(2030, 1, 1), UploadPreference.MONTHLY, SignatureMethod.INTEGRATOR);

        assertThat(periods).hasSize(12);
        assertThat(periods).extracting(EdefterPeriod::getPeriodMonth).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        assertThat(periods).allSatisfy(p -> {
            assertThat(p.getPeriodYear()).isEqualTo(2030);
            assertThat(p.getStatus()).isEqualTo(EdefterState.DRAFT);
            assertThat(p.getStartDate().getDayOfMonth()).isEqualTo(1);
            assertThat(p.getEndDate()).isEqualTo(p.getStartDate().withDayOfMonth(p.getStartDate().lengthOfMonth()));
            assertThat(p.getSubmissionDeadline()).isNotNull();
            assertThat(p.getSubmissionDeadline()).isAfter(p.getEndDate());  // MONTH_PLUS_N
        });
        // Şubat = 28 gün (2030 artık yıl değil)
        assertThat(periods.get(1).getEndDate()).isEqualTo(LocalDate.of(2030, 2, 28));

        FiscalYear reFy = fiscalYearRepository.findById(fy.getId()).orElseThrow();
        assertThat(reFy.getEdefterEnabled()).isTrue();
        assertThat(reFy.getUploadPreference()).isEqualTo(UploadPreference.MONTHLY);
        assertThat(reFy.getSignatureMethod()).isEqualTo(SignatureMethod.INTEGRATOR);
    }

    @Test
    void enableEdefter_secondCall_isIdempotent_noDuplicatePeriods() {
        FiscalYear fy = fiscalYear(2031, FiscalYearStatus.OPEN);
        periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);

        assertThat(periodRepository.findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(COMPANY, fy.getId())).hasSize(12);
    }

    @Test
    void changeUploadPreference_withinWindow_recomputesDeadlines() {
        // 2030 mali yılı; global PREFERENCE_CHANGE_WINDOW = 2030-01-31; "bugün" (2026) ÖNCE → izinli.
        FiscalYear fy = fiscalYear(2030, FiscalYearStatus.OPEN);
        periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        LocalDate deadlineBefore = periodRepository
                .findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(COMPANY, fy.getId()).get(0).getSubmissionDeadline();

        FiscalYear updated = periodService.changeUploadPreference(
                COMPANY, 1L, fy.getId(), UploadPreference.TAX_PERIOD_BASED, LocalDate.of(2030, 3, 1));

        assertThat(updated.getUploadPreference()).isEqualTo(UploadPreference.TAX_PERIOD_BASED);
        assertThat(updated.getPreferenceEffectiveDate()).isEqualTo(LocalDate.of(2030, 3, 1));
        // Ocak dönemi: aylık = 4. ayın 14'ü (14.05), geçici vergi bazlı = Mart çeyreği + 3 ay (14.06)
        LocalDate deadlineAfter = periodRepository
                .findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(COMPANY, fy.getId()).get(0).getSubmissionDeadline();
        assertThat(deadlineBefore).isEqualTo(LocalDate.of(2030, 5, 14));
        assertThat(deadlineAfter).isEqualTo(LocalDate.of(2030, 6, 14));
    }

    @Test
    void listPeriods_recomputesDeadlineOfStaleRuleVersion() {
        FiscalYear fy = fiscalYear(2031, FiscalYearStatus.OPEN);
        periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        var first = periodRepository.findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(COMPANY, fy.getId()).get(0);
        first.setDeadlineRuleVersion("v0-draft");
        first.setSubmissionDeadline(LocalDate.of(2031, 4, 30));
        periodRepository.saveAndFlush(first);

        var listed = periodService.listPeriods(COMPANY, fy.getId()).get(0);

        assertThat(listed.getDeadlineRuleVersion()).isEqualTo("v1-2026");
        assertThat(listed.getSubmissionDeadline()).isEqualTo(LocalDate.of(2031, 5, 14));
    }

    @Test
    void changeUploadPreference_windowClosed_rejected() {
        // 2024 mali yılı; pencere 2024-01-31; "bugün" (2026) SONRA → kapalı.
        FiscalYear fy = fiscalYear(2024, FiscalYearStatus.OPEN);
        periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);

        assertThatThrownBy(() -> periodService.changeUploadPreference(
                COMPANY, 1L, fy.getId(), UploadPreference.TAX_PERIOD_BASED, null))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("PREFERENCE_CHANGE_WINDOW_CLOSED"));
    }

    @Test
    void changeUploadPreference_whenAnyPeriodHardLocked_rejected() {
        FiscalYear fy = fiscalYear(2030, FiscalYearStatus.OPEN);
        List<EdefterPeriod> periods = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        EdefterPeriod jan = periods.get(0);
        jan.setStatus(EdefterState.LOCKED);
        periodRepository.saveAndFlush(jan);

        assertThatThrownBy(() -> periodService.changeUploadPreference(
                COMPANY, 1L, fy.getId(), UploadPreference.TAX_PERIOD_BASED, null))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("PREFERENCE_CHANGE_NOT_ALLOWED"));

        assertThat(periodService.isPreferenceChangeAllowed(COMPANY, fy.getId())).isFalse();
    }

    @Test
    void recomputeRollups_countsPostedEntriesInDateRange_andDerivesAccountingStatus() {
        FiscalYear fy = fiscalYear(2029, FiscalYearStatus.OPEN);
        List<EdefterPeriod> periods = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        EdefterPeriod march = periods.get(2); // 2029-03

        // 2029-03 içinde 2 dengeli fiş + 1 DRAFT (sayılmaz) + 1 başka ayda (sayılmaz)
        persistEntry(LocalDate.of(2029, 3, 10), JournalStatus.POSTED, "100.01", "600.01", "500.00");
        persistEntry(LocalDate.of(2029, 3, 20), JournalStatus.POSTED, "120.01", "391.01", "180.00");
        persistEntry(LocalDate.of(2029, 3, 25), JournalStatus.DRAFT, "100.01", "600.01", "999.00");
        persistEntry(LocalDate.of(2029, 4, 1), JournalStatus.POSTED, "100.01", "600.01", "777.00");

        EdefterPeriod re = periodService.recomputeRollups(COMPANY, march.getId());
        assertThat(re.getJournalEntryCount()).isEqualTo(2);
        assertThat(re.getTotalDebit()).isEqualByComparingTo("680.00");
        assertThat(re.getTotalCredit()).isEqualByComparingTo("680.00");
        assertThat(re.getAccountingPeriodStatus().name()).isEqualTo("OPEN");
    }

    @Test
    void recomputeRollups_lockedPeriod_isFrozen_notRecomputed() {
        FiscalYear fy = fiscalYear(2028, FiscalYearStatus.OPEN);
        List<EdefterPeriod> periods = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        EdefterPeriod jan = periods.get(0);
        jan.setStatus(EdefterState.LOCKED);
        jan.setJournalEntryCount(99);
        jan.setTotalDebit(new BigDecimal("12345.00"));
        periodRepository.saveAndFlush(jan);

        persistEntry(LocalDate.of(2028, 1, 15), JournalStatus.POSTED, "100.01", "600.01", "1.00");
        EdefterPeriod re = periodService.recomputeRollups(COMPANY, jan.getId());
        assertThat(re.getJournalEntryCount()).isEqualTo(99); // dondurulmuş
        assertThat(re.getTotalDebit()).isEqualByComparingTo("12345.00");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void persistEntry(LocalDate date, JournalStatus status, String debitAcc, String creditAcc, String amount) {
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("F3-JE-" + (seq++));
        e.setEntryDate(date);
        e.setStatus(status);
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode(debitAcc);
        d.setDebit(new BigDecimal(amount));
        e.addLine(d);
        JournalEntryLine c = new JournalEntryLine();
        c.setAccountCode(creditAcc);
        c.setCredit(new BigDecimal(amount));
        e.addLine(c);
        journalEntryRepository.saveAndFlush(e);
    }
}
