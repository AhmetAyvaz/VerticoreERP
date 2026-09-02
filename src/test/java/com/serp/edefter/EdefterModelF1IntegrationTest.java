package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.audit.AuditSeverity;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.edefter.EdefterEnums.AccountingPeriodStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBookType;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterLockStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.GenerationRunKind;
import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterArtifact;
import com.serp.domain.edefter.EdefterGenerationRun;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.edefter.EdefterSignature;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterGenerationRunRepository;
import com.serp.repository.edefter.EdefterJobRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterRuleVersionRepository;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.repository.edefter.EdefterStateTransitionRepository;
import com.serp.service.AuditLogService;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterStateTransitionService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 1 - e-Defter Management Engine temel katman.
 *
 * <p>Gerçek PostgreSQL, {@code @Transactional} rollback. KAPSAM: şema doğrulama (context
 * açılışı), enum STRING kalıcılığı (native sütun kontrolü), jsonb sütunları, state machine
 * geçiş grafiği + {@code EdefterStateTransitionService} (tek geçiş kapısı, geçersiz geçiş →
 * {@code INVALID_STATE_TRANSITION} 409 + iz kaydı + audit), versiyonlu kural kaydı seed'i,
 * FiscalYear ve JournalEntry'nin yeni e-Defter kolonları.
 */
@SpringBootTest
@Transactional
class EdefterModelF1IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired EdefterStateTransitionRepository transitionRepository;
    @Autowired EdefterJobRepository jobRepository;
    @Autowired EdefterGenerationRunRepository generationRunRepository;
    @Autowired EdefterArtifactRepository artifactRepository;
    @Autowired EdefterSignatureRepository signatureRepository;
    @Autowired EdefterRuleVersionRepository ruleVersionRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired EdefterStateTransitionService stateTransitionService;
    @Autowired EntityManager em;

    @MockBean AuditLogService auditLogService;

    private long seq = System.nanoTime() % 100000;

    // ═══ state machine grafiği (spec §7) ═══════════════════════════════════

    @Test
    void stateGraph_allowsSpecTransitions_rejectsIllegalOnes() {
        assertThat(EdefterState.DRAFT.canTransitionTo(EdefterState.PRECHECK_RUNNING)).isTrue();
        assertThat(EdefterState.PRECHECK_PASSED.canTransitionTo(EdefterState.NUMBERING)).isTrue();
        assertThat(EdefterState.NUMBERED.canTransitionTo(EdefterState.LOCKING)).isTrue();
        assertThat(EdefterState.LOCKING.canTransitionTo(EdefterState.LOCKED)).isTrue();
        assertThat(EdefterState.GIB_APPROVED.canTransitionTo(EdefterState.ARCHIVING)).isTrue();
        assertThat(EdefterState.GIB_REJECTED.canTransitionTo(EdefterState.GENERATING)).isTrue();

        // yasak sıçramalar
        assertThat(EdefterState.DRAFT.canTransitionTo(EdefterState.LOCKED)).isFalse();
        assertThat(EdefterState.DRAFT.canTransitionTo(EdefterState.GIB_APPROVED)).isFalse();
        assertThat(EdefterState.LOCKED.canTransitionTo(EdefterState.CANCELLED)).isFalse();  // numaralandırma sonrası iptal YOK
        assertThat(EdefterState.ARCHIVED.allowedNext()).isEmpty();                          // terminal
        assertThat(EdefterState.CANCELLED.allowedNext()).isEmpty();

        // hard-lock eşiği: LOCKING ve sonrası yevmiye kayıtları dokunulamaz (spec §8/§9)
        assertThat(EdefterState.PRECHECK_PASSED.isJournalHardLocked()).isFalse();
        assertThat(EdefterState.NUMBERED.isJournalHardLocked()).isFalse();
        assertThat(EdefterState.LOCKING.isJournalHardLocked()).isTrue();
        assertThat(EdefterState.LOCKED.isJournalHardLocked()).isTrue();
        assertThat(EdefterState.GIB_APPROVED.isJournalHardLocked()).isTrue();
        assertThat(EdefterState.CANCELLED.isJournalHardLocked()).isFalse();
    }

    @Test
    void transitionService_validTransition_updatesStatus_writesTrailAndAudit() {
        EdefterPeriod p = persistPeriod(EdefterState.DRAFT);

        stateTransitionService.transition(p, EdefterState.PRECHECK_RUNNING, 7L, "başlatıldı", "job-1", "corr-1");
        em.flush();
        em.clear();

        EdefterPeriod reloaded = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(EdefterState.PRECHECK_RUNNING);

        List<com.serp.domain.edefter.EdefterStateTransition> trail =
                transitionRepository.findByPeriodIdOrderByIdAsc(p.getId());
        assertThat(trail).hasSize(1);
        assertThat(trail.get(0).getFromState()).isEqualTo(EdefterState.DRAFT);
        assertThat(trail.get(0).getToState()).isEqualTo(EdefterState.PRECHECK_RUNNING);
        assertThat(trail.get(0).getCorrelationId()).isEqualTo("corr-1");
        assertThat(trail.get(0).getJobId()).isEqualTo("job-1");

        verify(auditLogService).edefter(
                eq(AuditSeverity.INFO), eq(COMPANY), eq("EDEFTER_STATE_TRANSITION"),
                any(), eq("EdefterPeriod"), eq(p.getId()), eq(7L), eq("STATE_TRANSITION"),
                eq("DRAFT"), eq("PRECHECK_RUNNING"), eq("corr-1"), eq("job-1"));
    }

    @Test
    void transitionService_illegalTransition_throwsEdefterException_409_noStatusChange() {
        EdefterPeriod p = persistPeriod(EdefterState.DRAFT);

        assertThatThrownBy(() -> stateTransitionService.transition(
                p, EdefterState.LOCKED, 1L, "hile", null, "corr-x"))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> {
                    EdefterException ex = (EdefterException) e;
                    assertThat(ex.getCode()).isEqualTo("INVALID_STATE_TRANSITION");
                    assertThat(ex.getStatus().value()).isEqualTo(409);
                    assertThat(ex.getCorrelationId()).isEqualTo("corr-x");
                });

        em.flush();
        em.clear();
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.DRAFT);
        assertThat(transitionRepository.findByPeriodIdOrderByIdAsc(p.getId())).isEmpty();
    }

    @Test
    void transitionService_sameState_isIdempotentNoOp() {
        EdefterPeriod p = persistPeriod(EdefterState.GENERATED);
        stateTransitionService.transition(p, EdefterState.GENERATED, 1L, null, null, "c");
        assertThat(transitionRepository.findByPeriodIdOrderByIdAsc(p.getId())).isEmpty();
    }

    // ═══ enum STRING kalıcılığı + jsonb ═══════════════════════════════════

    @Test
    void edefterPeriod_enumsPersistedAsStrings_verifiedNatively() {
        EdefterPeriod p = persistPeriod(EdefterState.NUMBERED);
        p.setAccountingPeriodStatus(AccountingPeriodStatus.CLOSED);
        p.setEdefterLockStatus(EdefterLockStatus.LOCKED);
        p.setTotalDebit(new BigDecimal("12345.67"));
        p.setTotalCredit(new BigDecimal("12345.67"));
        Long id = periodRepository.saveAndFlush(p).getId();
        em.clear();

        Object status = em.createNativeQuery("select status from edefter_periods where id = :id")
                .setParameter("id", id).getSingleResult();
        assertThat(status).isEqualTo("NUMBERED");
        Object lock = em.createNativeQuery("select edefter_lock_status from edefter_periods where id = :id")
                .setParameter("id", id).getSingleResult();
        assertThat(lock).isEqualTo("LOCKED");

        EdefterPeriod re = periodRepository.findById(id).orElseThrow();
        assertThat(re.getAccountingPeriodStatus()).isEqualTo(AccountingPeriodStatus.CLOSED);
        assertThat(re.getTotalDebit()).isEqualByComparingTo("12345.67");
    }

    @Test
    void edefterJob_progressJsonb_roundTrips() {
        EdefterJob j = new EdefterJob();
        j.setJobId("jb-" + (seq++));
        j.setCompanyId(COMPANY);
        j.setOperation(EdefterJobOperation.EDEFTER_PRECHECK);
        j.setIdempotencyKey("idem-" + (seq++));
        j.setCorrelationId("corr");
        j.setProgressJson("{\"step\":\"validating\",\"pct\":42}");
        Long id = jobRepository.saveAndFlush(j).getId();
        em.clear();

        Object pct = em.createNativeQuery("select (progress_json ->> 'pct')::int from edefter_jobs where id = :id")
                .setParameter("id", id).getSingleResult();
        assertThat(((Number) pct).intValue()).isEqualTo(42);
    }

    @Test
    void generationRun_and_artifact_and_signature_persist_withDistinctHashSignatureCert() {
        EdefterPeriod p = persistPeriod(EdefterState.GENERATING);

        EdefterGenerationRun run = new EdefterGenerationRun();
        run.setCompanyId(COMPANY);
        run.setPeriodId(p.getId());
        run.setRunKind(GenerationRunKind.XML);
        run.setGeneratorVersion("edefter-gen/1.0.0");
        run.setInputSnapshotJson("{\"journalEntryIds\":[1,2,3],\"technicalRuleVersion\":\"v0-draft\"}");
        Long runId = generationRunRepository.saveAndFlush(run).getId();

        EdefterArtifact art = new EdefterArtifact();
        art.setCompanyId(COMPANY);
        art.setPeriodId(p.getId());
        art.setArtifactType(EdefterArtifactType.JOURNAL_XML);
        art.setBookType(EdefterBookType.JOURNAL);
        art.setFileName("journal-2026-06-part1.xml");
        art.setStorageKey("uploads/edefter/1/" + p.getId() + "/journal-2026-06-part1.xml");
        art.setFileSize(2048L);
        art.setSha256Hash("a".repeat(64));
        art.setGenerationRunId(runId);
        Long artId = artifactRepository.saveAndFlush(art).getId();

        // spec §24 - HASH ≠ SIGNATURE ≠ CERTIFICATE: hepsi AYRI alanlar.
        EdefterSignature sig = new EdefterSignature();
        sig.setCompanyId(COMPANY);
        sig.setPeriodId(p.getId());
        sig.setArtifactId(artId);
        sig.setSha256Hash("a".repeat(64));            // imzalanan içeriğin hash'i
        sig.setSignatureValue("BASE64-XADES-BLOB");   // imzanın KENDİSİ (ayrı)
        sig.setSignatureFormat("XAdES-BES");
        sig.setCertificateSerial("00:11:22:33");
        sig.setCertificateSubject("CN=DEMO TICARET AS, O=DEMO");
        sig.setSignerProvider(SignerProviderType.INTEGRATOR);
        signatureRepository.saveAndFlush(sig);
        em.clear();

        EdefterSignature reSig = signatureRepository.findByArtifactId(artId).get(0);
        assertThat(reSig.getSha256Hash()).isNotEqualTo(reSig.getSignatureValue());
        assertThat(reSig.getSignerProvider()).isEqualTo(SignerProviderType.INTEGRATOR);
        assertThat(generationRunRepository.findByPeriodIdOrderByIdDesc(p.getId())).hasSize(1);
        assertThat(artifactRepository.findByPeriodIdAndArtifactType(p.getId(), EdefterArtifactType.JOURNAL_XML)).hasSize(1);
    }

    // ═══ versiyonlu kural kaydı (spec §36/§67) ═════════════════════════════

    @Test
    void ruleRegistry_seedRowsPresent_andFlaggedPendingVerification() {
        var maxSize = ruleVersionRepository.findByRuleCodeAndIsActiveTrue("MAX_FILE_SIZE_BYTES");
        assertThat(maxSize).isNotEmpty();
        assertThat(maxSize.get(0).getSourceReference()).contains("PENDING_VERIFICATION");
        assertThat(maxSize.get(0).getValueJson()).contains("209715200");

        assertThat(ruleVersionRepository.findByRuleCodeAndIsActiveTrue("RETENTION_YEARS")).isNotEmpty();
        assertThat(ruleVersionRepository.findByRuleCodeAndIsActiveTrue("DEADLINE_FORMULA")).isNotEmpty();
        assertThat(ruleVersionRepository.findByRuleCodeAndIsActiveTrue("SUBMITTABLE_ARTIFACTS")).isNotEmpty();
    }

    // ═══ FiscalYear + JournalEntry yeni kolonlar ══════════════════════════

    @Test
    void fiscalYear_edefterFields_roundTrip() {
        FiscalYear fy = fiscalYearRepository.findByCompanyIdOrderByStartDateDesc(COMPANY).get(0);
        fy.setEdefterEnabled(true);
        fy.setEdefterStartDate(LocalDate.of(fy.getYear(), 1, 1));
        fy.setUploadPreference(UploadPreference.MONTHLY);
        fy.setSignatureMethod(com.serp.domain.edefter.EdefterEnums.SignatureMethod.INTEGRATOR);
        fy.setTechnicalRuleVersion("v0-draft");
        Long id = fiscalYearRepository.saveAndFlush(fy).getId();
        em.clear();

        FiscalYear re = fiscalYearRepository.findById(id).orElseThrow();
        assertThat(re.getEdefterEnabled()).isTrue();
        assertThat(re.getUploadPreference()).isEqualTo(UploadPreference.MONTHLY);
        assertThat(re.getYear()).isNotNull();
        Object pref = em.createNativeQuery("select upload_preference from fiscal_years where id = :id")
                .setParameter("id", id).getSingleResult();
        assertThat(pref).isEqualTo("MONTHLY");
    }

    @Test
    void journalEntry_edefterNumberingColumns_roundTrip() {
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("F1-JE-" + (seq++));
        e.setEntryDate(LocalDate.of(2026, 6, 15));
        e.setStatus(JournalStatus.POSTED);
        JournalEntryLine l1 = new JournalEntryLine();
        l1.setAccountCode("100.01");
        l1.setDebit(new BigDecimal("100.00"));
        e.addLine(l1);
        JournalEntryLine l2 = new JournalEntryLine();
        l2.setAccountCode("600.01");
        l2.setCredit(new BigDecimal("100.00"));
        e.addLine(l2);
        // Gerçek akış (bkz. FAZ 5 numaralandırma motoru): önce fiş+satırlar kaydedilir, SONRA
        // müteselsil numaralar atanır. (Kilit trigger'ı V94 - numaralı fişe satır INSERT edilemez.)
        Long id = journalEntryRepository.saveAndFlush(e).getId();
        em.clear();
        JournalEntry persisted = journalEntryRepository.findById(id).orElseThrow();
        persisted.setEdefterJournalNumber(4242L);
        long ln = 1;
        for (JournalEntryLine l : persisted.getLines()) {
            l.setEdefterLineNumber(ln++);
        }
        journalEntryRepository.saveAndFlush(persisted);
        em.clear();

        JournalEntry re = journalEntryRepository.findById(id).orElseThrow();
        assertThat(re.getEdefterJournalNumber()).isEqualTo(4242L);
        assertThat(re.getLines()).extracting(JournalEntryLine::getEdefterLineNumber)
                .containsExactlyInAnyOrder(1L, 2L);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private EdefterPeriod persistPeriod(EdefterState status) {
        // Kendi izole mali yılını oluşturur - paylaşımlı dev DB'de "en yeni mali yıl"
        // global durumuna / o yıla önceden eklenmiş dönemlere bağımlı kalmaz (bkz. F3-F9).
        int yr = 5000 + (int) (seq % 900);
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(yr, 1, 1));
        fy.setEndDate(LocalDate.of(yr, 12, 31));
        fy.setStatus(com.serp.domain.company.FiscalYearStatus.OPEN);
        fy.setYear(yr);
        fy = fiscalYearRepository.saveAndFlush(fy);
        EdefterPeriod p = new EdefterPeriod();
        p.setCompanyId(COMPANY);
        p.setFiscalYearId(fy.getId());
        p.setPeriodYear(yr);
        p.setPeriodMonth((int) (seq++ % 12) + 1);
        p.setStartDate(LocalDate.of(p.getPeriodYear(), p.getPeriodMonth(), 1));
        p.setEndDate(p.getStartDate().withDayOfMonth(p.getStartDate().lengthOfMonth()));
        p.setStatus(status);
        return periodRepository.saveAndFlush(p);
    }
}
