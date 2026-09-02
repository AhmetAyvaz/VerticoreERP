package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterLockStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.AccountingPeriodLockService;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterJournalLockService;
import com.serp.service.edefter.EdefterNumberingEngine;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 5 - müteselsil numaralandırma + hard lock (spec §14-17, §8).
 *
 * <p>KAPSAM: deterministik sıra; müteselsil (mali yıl boyu kesintisiz) - Şubat, Ocak'ın
 * bittiği yerden devam; önceki ay numaralanmadan Şubat → 409; yanlış state → 409; gerçek
 * advisory-lock çakışması → CONCURRENT_OPERATION; kilit sonrası DEĞİŞTİRME 4 katmanda da
 * reddedilir (DB trigger + EdefterJournalLockService + AccountingPeriodLockService); satır
 * numaraları da atanır; dönem alanları (start/end/lockedAt/LOCKED) set.
 */
@SpringBootTest
@Transactional
class EdefterNumberingF5IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired EdefterJournalLockService edefterJournalLockService;
    @Autowired AccountingPeriodLockService accountingPeriodLockService;
    @Autowired com.serp.service.edefter.EdefterPeriodService periodService;
    @Autowired DataSource dataSource;

    private long seq = System.nanoTime() % 100000;

    private List<EdefterPeriod> enable(int year) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        return periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
    }

    private void setState(EdefterPeriod p, EdefterState s) {
        p.setStatus(s);
        periodRepository.saveAndFlush(p);
    }

    private JournalEntry postedEntry(LocalDate date, String amount, LocalDateTime createdAt) {
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("F5-" + (seq++));
        e.setEntryDate(date);
        e.setStatus(JournalStatus.POSTED);
        e.setCreatedAt(createdAt);
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode("100.01");
        d.setDebit(new BigDecimal(amount));
        e.addLine(d);
        JournalEntryLine c = new JournalEntryLine();
        c.setAccountCode("600.01");
        c.setCredit(new BigDecimal(amount));
        e.addLine(c);
        return journalEntryRepository.saveAndFlush(e);
    }

    // ═══════════════════════════════════════════════════════════════════════

    @Test
    void number_assignsDeterministicSequence_fromOne_andLocks() {
        List<EdefterPeriod> periods = enable(2060);
        EdefterPeriod jan = periods.get(0);
        setState(jan, EdefterState.PRECHECK_PASSED);

        // sıralama: tarih, sonra created_at, sonra id
        JournalEntry e3 = postedEntry(LocalDate.of(2060, 1, 20), "30", LocalDateTime.of(2060, 1, 20, 9, 0));
        JournalEntry e1 = postedEntry(LocalDate.of(2060, 1, 5), "10", LocalDateTime.of(2060, 1, 5, 9, 0));
        JournalEntry e2 = postedEntry(LocalDate.of(2060, 1, 5), "20", LocalDateTime.of(2060, 1, 5, 15, 0));

        var r = numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "job-a", "corr-a");

        assertThat(r.startNumber()).isEqualTo(1);
        assertThat(r.endNumber()).isEqualTo(3);
        assertThat(r.entryCount()).isEqualTo(3);
        assertThat(r.lineCount()).isEqualTo(6);

        assertThat(journalEntryRepository.findById(e1.getId()).orElseThrow().getEdefterJournalNumber()).isEqualTo(1L);
        assertThat(journalEntryRepository.findById(e2.getId()).orElseThrow().getEdefterJournalNumber()).isEqualTo(2L);
        assertThat(journalEntryRepository.findById(e3.getId()).orElseThrow().getEdefterJournalNumber()).isEqualTo(3L);

        JournalEntry re1 = journalEntryRepository.findById(e1.getId()).orElseThrow();
        assertThat(re1.getLines()).allSatisfy(l -> assertThat(l.getEdefterLineNumber()).isNotNull());
        assertThat(re1.getEdefterPeriodId()).isEqualTo(jan.getId());

        EdefterPeriod reJan = periodRepository.findById(jan.getId()).orElseThrow();
        assertThat(reJan.getStatus()).isEqualTo(EdefterState.LOCKED);
        assertThat(reJan.getEdefterLockStatus()).isEqualTo(EdefterLockStatus.LOCKED);
        assertThat(reJan.getStartJournalNumber()).isEqualTo(1L);
        assertThat(reJan.getEndJournalNumber()).isEqualTo(3L);
        assertThat(reJan.getLockedAt()).isNotNull();
    }

    @Test
    void number_isMuteselsil_februaryContinuesFromJanuary() {
        List<EdefterPeriod> periods = enable(2061);
        EdefterPeriod jan = periods.get(0);
        EdefterPeriod feb = periods.get(1);
        setState(jan, EdefterState.PRECHECK_PASSED);
        setState(feb, EdefterState.PRECHECK_PASSED);
        postedEntry(LocalDate.of(2061, 1, 10), "10", LocalDateTime.of(2061, 1, 10, 9, 0));
        postedEntry(LocalDate.of(2061, 1, 20), "20", LocalDateTime.of(2061, 1, 20, 9, 0));
        postedEntry(LocalDate.of(2061, 2, 3), "30", LocalDateTime.of(2061, 2, 3, 9, 0));

        var janR = numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "j1", "c1");
        var febR = numberingEngine.numberAndLock(COMPANY, feb.getId(), 1L, "j2", "c2");

        assertThat(janR.endNumber()).isEqualTo(2);
        assertThat(febR.startNumber()).isEqualTo(3); // müteselsil - kesintisiz
        assertThat(febR.endNumber()).isEqualTo(3);
    }

    @Test
    void number_februaryBeforeJanuary_rejected() {
        List<EdefterPeriod> periods = enable(2062);
        EdefterPeriod jan = periods.get(0);
        EdefterPeriod feb = periods.get(1);
        setState(feb, EdefterState.PRECHECK_PASSED);
        postedEntry(LocalDate.of(2062, 2, 3), "30", LocalDateTime.of(2062, 2, 3, 9, 0));

        assertThatThrownBy(() -> numberingEngine.numberAndLock(COMPANY, feb.getId(), 1L, "j", "c"))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("EARLIER_PERIOD_NOT_NUMBERED"));
    }

    @Test
    void number_wrongState_rejected() {
        List<EdefterPeriod> periods = enable(2063);
        EdefterPeriod jan = periods.get(0); // DRAFT
        assertThatThrownBy(() -> numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "j", "c"))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("INVALID_STATE_FOR_NUMBERING"));
    }

    @Test
    void number_concurrentAdvisoryLockHeld_rejected() throws Exception {
        List<EdefterPeriod> periods = enable(2064);
        EdefterPeriod jan = periods.get(0);
        setState(jan, EdefterState.PRECHECK_PASSED);
        int fyKey = jan.getFiscalYearId().intValue();

        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            try (Connection c = dataSource.getConnection()) {
                c.setAutoCommit(false);
                try (var st = c.prepareStatement("SELECT pg_advisory_xact_lock(?, ?)")) {
                    st.setInt(1, EdefterNumberingEngine.LOCK_NAMESPACE);
                    st.setInt(2, fyKey);
                    st.execute();
                }
                acquired.countDown();
                release.await(10, TimeUnit.SECONDS);
                c.rollback();
            } catch (Exception ex) {
                acquired.countDown();
            }
        });
        holder.start();
        assertThat(acquired.await(10, TimeUnit.SECONDS)).isTrue();

        try {
            assertThatThrownBy(() -> numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "j", "c"))
                    .isInstanceOf(EdefterException.class)
                    .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("CONCURRENT_OPERATION"));
        } finally {
            release.countDown();
            holder.join(10_000);
        }
    }

    @Test
    void afterLock_dbTrigger_blocksLineAmountChange() {
        List<EdefterPeriod> periods = enable(2065);
        EdefterPeriod jan = periods.get(0);
        setState(jan, EdefterState.PRECHECK_PASSED);
        JournalEntry e = postedEntry(LocalDate.of(2065, 1, 10), "100", LocalDateTime.of(2065, 1, 10, 9, 0));
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "j", "c");

        JournalEntry locked = journalEntryRepository.findById(e.getId()).orElseThrow();
        locked.getLines().get(0).setDebit(new BigDecimal("999"));
        assertThatThrownBy(() -> journalEntryRepository.saveAndFlush(locked))
                .hasStackTraceContaining("PERIOD_LOCKED");
    }

    @Test
    void afterLock_serviceGuards_blockNewPostingToThatDate() {
        List<EdefterPeriod> periods = enable(2066);
        EdefterPeriod jan = periods.get(0);
        setState(jan, EdefterState.PRECHECK_PASSED);
        postedEntry(LocalDate.of(2066, 1, 10), "100", LocalDateTime.of(2066, 1, 10, 9, 0));
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "j", "c");

        assertThat(edefterJournalLockService.isEdefterLocked(COMPANY, LocalDate.of(2066, 1, 15))).isTrue();
        assertThatThrownBy(() -> edefterJournalLockService.assertNotEdefterLocked(COMPANY, LocalDate.of(2066, 1, 15)))
                .isInstanceOf(com.serp.service.BusinessRuleViolationException.class);
        // AccountingPeriodLockService de artık e-Defter kilidini uygular
        assertThatThrownBy(() -> accountingPeriodLockService.assertNotLocked(COMPANY, LocalDate.of(2066, 1, 15)))
                .isInstanceOf(com.serp.service.BusinessRuleViolationException.class)
                .hasMessageContaining("e-Defter");
        // kilitli olmayan bir dönem (Şubat) sorunsuz
        edefterJournalLockService.assertNotEdefterLocked(COMPANY, LocalDate.of(2066, 2, 15));
    }
}
