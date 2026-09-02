package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalDocumentType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterJobRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterPrecheckResultRepository;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterPreflightAuditEngine;
import com.serp.service.edefter.EdefterPreflightRunner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - ön-uçuş denetim motoru (spec §10-12).
 *
 * <p>KAPSAM: temiz dönem → passed; AUD-001 taslak, AUD-002 dengesiz, AUD-003 negatif/çift,
 * AUD-004 geçersiz hesap, AUD-008 kursuz döviz → ERROR + passed=false; DOC-001 belge no/tarih
 * eksik → WARNING (bloke etmez); TEC-000 özet INFO; bulgular {@code edefter_precheck_results}'a
 * runId ile yazılır; runner PRECHECK_RUNNING → PRECHECK_PASSED / PRECHECK_FAILED.
 */
@SpringBootTest
@Transactional
class EdefterPreflightF4IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterPreflightAuditEngine engine;
    @Autowired EdefterPreflightRunner runner;
    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired EdefterPrecheckResultRepository resultRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired EdefterJobRepository jobRepository;

    private long seq = System.nanoTime() % 100000;

    private EdefterPeriod marchPeriod(int year) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        List<EdefterPeriod> periods = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        return periods.get(2); // March
    }

    private JournalEntry entry(LocalDate date, JournalStatus status) {
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("F4-" + (seq++));
        e.setEntryDate(date);
        e.setStatus(status);
        return e;
    }

    private JournalEntryLine line(String acc, String debit, String credit) {
        JournalEntryLine l = new JournalEntryLine();
        l.setAccountCode(acc);
        l.setDebit(debit == null ? BigDecimal.ZERO : new BigDecimal(debit));
        l.setCredit(credit == null ? BigDecimal.ZERO : new BigDecimal(credit));
        return l;
    }

    private long runFor(EdefterPeriod p) {
        long runId = seq++;
        var s = engine.run(COMPANY, p.getId(), runId);
        return runId;
    }

    // ═══════════════════════════════════════════════════════════════════════

    @Test
    void cleanPeriod_balancedPostedEntries_passes() {
        EdefterPeriod p = marchPeriod(2040);
        JournalEntry e = entry(LocalDate.of(2040, 3, 10), JournalStatus.POSTED);
        e.addLine(line("100.01", "500.00", null));
        e.addLine(line("600.01", null, "500.00"));
        journalEntryRepository.saveAndFlush(e);

        var s = engine.run(COMPANY, p.getId(), seq++);
        assertThat(s.passed()).isTrue();
        assertThat(s.errors()).isZero();
    }

    @Test
    void draftEntry_aud001_error_failsPrecheck() {
        EdefterPeriod p = marchPeriod(2041);
        JournalEntry e = entry(LocalDate.of(2041, 3, 5), JournalStatus.DRAFT);
        e.addLine(line("100.01", "10.00", null));
        e.addLine(line("600.01", null, "10.00"));
        journalEntryRepository.saveAndFlush(e);

        long runId = seq++;
        var s = engine.run(COMPANY, p.getId(), runId);
        assertThat(s.passed()).isFalse();
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .anySatisfy(r -> assertThat(r.getCode()).isEqualTo("AUD-001"));
    }

    @Test
    void unbalancedEntry_aud002_error() {
        EdefterPeriod p = marchPeriod(2042);
        JournalEntry e = entry(LocalDate.of(2042, 3, 5), JournalStatus.POSTED);
        e.addLine(line("100.01", "100.00", null));
        e.addLine(line("600.01", null, "90.00"));
        journalEntryRepository.saveAndFlush(e);

        long runId = seq++;
        engine.run(COMPANY, p.getId(), runId);
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .anySatisfy(r -> assertThat(r.getCode()).isEqualTo("AUD-002"));
    }

    @Test
    void negativeAndDualSidedLines_aud003_error() {
        EdefterPeriod p = marchPeriod(2043);
        JournalEntry e = entry(LocalDate.of(2043, 3, 5), JournalStatus.POSTED);
        e.addLine(line("100.01", "-50.00", null));      // negatif
        e.addLine(line("600.01", "10.00", "60.00"));    // hem borç hem alacak
        journalEntryRepository.saveAndFlush(e);

        long runId = seq++;
        engine.run(COMPANY, p.getId(), runId);
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .filteredOn(r -> "AUD-003".equals(r.getCode())).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void invalidAccountCode_aud004_error() {
        EdefterPeriod p = marchPeriod(2044);
        JournalEntry e = entry(LocalDate.of(2044, 3, 5), JournalStatus.POSTED);
        e.addLine(line("999.99.YOK", "50.00", null));
        e.addLine(line("600.01", null, "50.00"));
        journalEntryRepository.saveAndFlush(e);

        long runId = seq++;
        var s = engine.run(COMPANY, p.getId(), runId);
        assertThat(s.passed()).isFalse();
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .anySatisfy(r -> assertThat(r.getCode()).isEqualTo("AUD-004"));
    }

    @Test
    void foreignCurrencyLineWithoutRate_aud008_error() {
        EdefterPeriod p = marchPeriod(2045);
        JournalEntry e = entry(LocalDate.of(2045, 3, 5), JournalStatus.POSTED);
        JournalEntryLine l = line("100.01", "500.00", null);
        l.setOriginalCurrency("USD");
        l.setExchangeRate(null);
        e.addLine(l);
        e.addLine(line("600.01", null, "500.00"));
        journalEntryRepository.saveAndFlush(e);

        long runId = seq++;
        engine.run(COMPANY, p.getId(), runId);
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .anySatisfy(r -> assertThat(r.getCode()).isEqualTo("AUD-008"));
    }

    @Test
    void documentTypeWithoutReference_doc001_warning_doesNotBlock() {
        EdefterPeriod p = marchPeriod(2046);
        JournalEntry e = entry(LocalDate.of(2046, 3, 5), JournalStatus.POSTED);
        JournalEntryLine l = line("120.01", "118.00", null);
        l.setDocumentType(JournalDocumentType.FATURA);
        l.setDocumentNumber(null);
        l.setDocumentDate(null);
        e.addLine(l);
        e.addLine(line("600.01", null, "118.00"));
        journalEntryRepository.saveAndFlush(e);

        long runId = seq++;
        var s = engine.run(COMPANY, p.getId(), runId);
        assertThat(s.passed()).isTrue(); // WARNING bloke etmez
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .anySatisfy(r -> {
                    assertThat(r.getCode()).isEqualTo("DOC-001");
                    assertThat(r.getSeverity().name()).isEqualTo("WARNING");
                });
    }

    @Test
    void technicalValidator_alwaysEmitsSummaryInfo() {
        EdefterPeriod p = marchPeriod(2047);
        long runId = seq++;
        engine.run(COMPANY, p.getId(), runId);
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId))
                .anySatisfy(r -> {
                    assertThat(r.getCode()).isEqualTo("TEC-000");
                    assertThat(r.getCheckGroup().name()).isEqualTo("TECHNICAL");
                });
    }

    @Test
    void engineWritesResultsWithRunId_andSetsPeriodPrecheckRunId() {
        EdefterPeriod p = marchPeriod(2048);
        long runId = seq++;
        var s = engine.run(COMPANY, p.getId(), runId);
        assertThat(resultRepository.findByRunIdOrderByIdAsc(runId)).hasSize(s.total());
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getPrecheckRunId()).isEqualTo(runId);
    }

    @Test
    void runner_transitionsPeriod_PRECHECK_RUNNING_toPassedOrFailed() {
        EdefterPeriod p = marchPeriod(2049);
        p.setStatus(EdefterState.PRECHECK_RUNNING);
        periodRepository.saveAndFlush(p);

        // temiz dönem → PASSED
        EdefterJob job = new EdefterJob();
        job.setJobId(UUID.randomUUID().toString());
        job.setCompanyId(COMPANY);
        job.setPeriodId(p.getId());
        job.setOperation(EdefterJobOperation.EDEFTER_PRECHECK);
        job.setIdempotencyKey("k-" + (seq++));
        job.setCorrelationId("c-" + (seq++));
        job.setCreatedBy(1L);
        job = jobRepository.saveAndFlush(job);

        String summary = runner.run(job, Map.of());
        assertThat(summary).contains("passed=true");
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.PRECHECK_PASSED);
    }

    @Test
    void runner_withBlockingFinding_transitionsToFailed() {
        EdefterPeriod p = marchPeriod(2050);
        JournalEntry e = entry(LocalDate.of(2050, 3, 5), JournalStatus.DRAFT); // AUD-001
        e.addLine(line("100.01", "1.00", null));
        e.addLine(line("600.01", null, "1.00"));
        journalEntryRepository.saveAndFlush(e);
        p.setStatus(EdefterState.PRECHECK_RUNNING);
        periodRepository.saveAndFlush(p);

        EdefterJob job = new EdefterJob();
        job.setJobId(UUID.randomUUID().toString());
        job.setCompanyId(COMPANY);
        job.setPeriodId(p.getId());
        job.setOperation(EdefterJobOperation.EDEFTER_PRECHECK);
        job.setIdempotencyKey("k-" + (seq++));
        job.setCorrelationId("c-" + (seq++));
        job.setCreatedBy(1L);
        job = jobRepository.saveAndFlush(job);

        runner.run(job, Map.of());
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.PRECHECK_FAILED);
    }
}
