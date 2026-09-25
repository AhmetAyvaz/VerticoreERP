package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.ArchiveVerifyResult;
import com.serp.domain.edefter.EdefterEnums.EdefterArtifactType;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.edefter.EdefterArchiveRecordRepository;
import com.serp.repository.edefter.EdefterArtifactRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterStateTransitionRepository;
import com.serp.service.edefter.EdefterArchiveService;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterGenerationRunner;
import com.serp.service.edefter.EdefterGibStatusService;
import com.serp.service.edefter.EdefterJobExecutor;
import com.serp.service.edefter.EdefterJobService;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterSigningRunner;
import com.serp.service.edefter.EdefterStateTransitionService;
import com.serp.service.edefter.EdefterSubmissionRunner;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.web.dto.IntegrationConfigDto;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 11 - uçtan uca kabul testi + §75 negatif senaryo matrisi.
 *
 * <p>MUTLU YOL: mali yıl → e-Defter etkinleştir → dengeli POSTED fişler → GERÇEK ön kontrol
 * (async job + runner) → müteselsil numaralandır + kilitle → XML + berat üret → imzala (sahte
 * sağlayıcı) → GİB'e gönder (MOCK) → GİB durumu (onaylandı) → arşivle → bütünlük doğrula.
 * Her aşamada state grafiği + değişmez iz + artifact/berat durumu doğrulanır.
 *
 * <p>NEGATİF MATRİS (spec §75): dengesiz fiş → ön kontrol FAILED + numaralandırma reddi;
 * ön kontrol yapılmadan numaralandırma; ay atlama (müteselsillik); kilitli fişte değişiklik
 * (DB trigger); LOCKED olmadan üretim; GENERATED olmadan imza; SIGNED olmadan gönderim;
 * GİB onayı olmadan arşiv; kilit sonrası tercih değişikliği; geçersiz state sıçraması;
 * arşiv dosyası kurcalanması → MISMATCH.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "edefter.storage.root=target/edefter-test-storage")
class EdefterEndToEndF11IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final String STORAGE_ROOT = "target/edefter-test-storage";

    @Autowired EdefterJobService jobService;
    @Autowired EdefterJobExecutor executor;
    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterGenerationRunner generationRunner;
    @Autowired EdefterSigningRunner signingRunner;
    @Autowired EdefterSubmissionRunner submissionRunner;
    @Autowired EdefterGibStatusService gibStatusService;
    @Autowired EdefterArchiveService archiveService;
    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterStateTransitionService stateTransitionService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired EdefterStateTransitionRepository transitionRepository;
    @Autowired EdefterArtifactRepository artifactRepository;
    @Autowired EdefterArchiveRecordRepository archiveRepository;
    @Autowired EdefterBeratRepository beratRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired IntegrationConfigService integrationConfigService;

    private long seq = System.nanoTime() % 100000;
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void setParam(String key, String value) {
        SystemParameter sp = systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(() -> {
            SystemParameter n = new SystemParameter();
            n.setCompanyId(COMPANY);
            n.setParamKey(key);
            n.setModule("EDEFTER");
            n.setDataType(ParameterDataType.STRING);
            return n;
        });
        sp.setParamValue(value);
        systemParameterRepository.saveAndFlush(sp);
    }

    /** bkz. kullanıcı talebi ("Entegrasyonlar ekranı") - gerçek imza/gönderim HTTP çağrılarını
     * yerel bir sahte "entegratör" sunucusuna yönlendirir (F7/F8/F9 ile AYNI desen). */
    private void activateEdefterIntegration() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/sign", exchange -> respond(exchange, 200,
                "{\"signatureValue\":\"SIG\",\"signatureFormat\":\"XAdES-BES\",\"algorithm\":\"SHA256withRSA\","
                        + "\"certificate\":{\"serial\":\"CERT-E2E\",\"subject\":\"CN=E2E-DEMO\",\"validFrom\":\"2025-01-01\",\"validTo\":\"2030-01-01\"}}"));
        server.createContext("/submit", exchange -> respond(exchange, 200,
                "{\"accepted\":true,\"gibReference\":\"REF\",\"gibSubmissionId\":\"SUB\",\"message\":\"ok\"}"));
        server.createContext("/status", exchange -> respond(exchange, 200,
                "{\"state\":\"APPROVED\",\"gibReference\":\"REF\",\"message\":\"onaylandı\"}"));
        server.start();
        String base = "http://localhost:" + server.getAddress().getPort();

        var dto = new IntegrationConfigDto();
        dto.setProviderCode("EDEFTER_INTEGRATOR");
        dto.setName("Test e-Defter Entegratörü " + (seq++));
        dto.setActive(true);
        dto.setTestMode(true);
        dto.setValues(Map.of(
                "signEndpoint", base + "/sign", "signingToken", "test-signing-token",
                "submitEndpoint", base + "/submit", "submissionToken", "test-submission-token",
                "statusEndpoint", base + "/status"));
        integrationConfigService.create(COMPANY, 1L, dto);
    }

    private void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, b.length);
        exchange.getResponseBody().write(b);
        exchange.close();
    }

    private FiscalYear fiscalYear(int year) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        return fiscalYearRepository.saveAndFlush(fy);
    }

    private void balancedEntries(int year, int month, int count) {
        for (int i = 0; i < count; i++) {
            JournalEntry e = new JournalEntry();
            e.setCompanyId(COMPANY);
            e.setEntryNumber("F11-" + (seq++));
            e.setEntryDate(LocalDate.of(year, month, 5 + i));
            e.setStatus(JournalStatus.POSTED);
            e.setCreatedAt(LocalDateTime.of(year, month, 5 + i, 9, 0));
            JournalEntryLine d = new JournalEntryLine();
            d.setAccountCode("100.01");
            d.setDebit(new BigDecimal("150.00"));
            e.addLine(d);
            JournalEntryLine c = new JournalEntryLine();
            c.setAccountCode("600.01");
            c.setCredit(new BigDecimal("150.00"));
            e.addLine(c);
            journalEntryRepository.saveAndFlush(e);
        }
    }

    /** Dönemi GERÇEK ön kontrol motoruyla PRECHECK_PASSED'e taşır (async job + runner). */
    private void realPrecheck(EdefterPeriod period) {
        EdefterPeriod fresh = periodRepository.findById(period.getId()).orElseThrow();
        stateTransitionService.transition(fresh, EdefterState.PRECHECK_RUNNING, 1L, "e2e", null, null);
        EdefterJob job = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_PRECHECK, period.getId(), Map.of());
        executor.runNow(job.getJobId());
    }

    private EdefterJob transientJob(Long periodId, EdefterJobOperation op) {
        EdefterJob j = new EdefterJob();
        j.setJobId(UUID.randomUUID().toString());
        j.setCompanyId(COMPANY);
        j.setPeriodId(periodId);
        j.setOperation(op);
        j.setIdempotencyKey("k-" + (seq++));
        j.setCorrelationId("c-" + (seq++));
        j.setCreatedBy(1L);
        return j;
    }

    // ═══════════════════════════════════════ MUTLU YOL ═══════════════════════════════════════

    @Autowired com.serp.repository.CompanyRepository companyRepositoryForProfile;

    @org.junit.jupiter.api.BeforeEach
    void completeEdefterProfile() {
        EdefterTestProfile.complete(companyRepositoryForProfile);
    }

    @Test
    void fullChain_journalToArchive_reachesArchived_withImmutableArtifactsAndAuditTrail() throws Exception {
        activateEdefterIntegration();
        int year = 2110;
        FiscalYear fy = fiscalYear(year);
        List<EdefterPeriod> periods = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        assertThat(periods).hasSize(12); // spec §3.1 - yalnızca AYLIK
        EdefterPeriod jan = periods.get(0);
        balancedEntries(year, 1, 3);

        // 1) GERÇEK ön kontrol
        realPrecheck(jan);
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.PRECHECK_PASSED);

        // 2) müteselsil numaralandırma + kilit
        var num = numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));
        assertThat(num.startNumber()).isEqualTo(1L);
        assertThat(num.entryCount()).isEqualTo(3);
        EdefterPeriod locked = periodRepository.findById(jan.getId()).orElseThrow();
        assertThat(locked.getStatus()).isEqualTo(EdefterState.LOCKED);
        assertThat(locked.getStatus().isJournalHardLocked()).isTrue();

        // 3) XML + berat üretimi
        generationRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_GENERATION), Map.of());
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.GENERATED);
        var artifacts = artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(jan.getId());
        assertThat(artifacts).isNotEmpty().allSatisfy(a -> {
            assertThat(a.getIsImmutable()).isTrue();
            assertThat(a.getSha256Hash()).hasSize(64);
        });
        assertThat(artifacts).anyMatch(a -> a.getArtifactType() == EdefterArtifactType.JOURNAL_XML);

        // 4) imzalama (sahte sağlayıcı - HASH ≠ SIGNATURE ≠ CERT ayrı)
        signingRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_SIGNING), Map.of());
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.SIGNED);

        // 5) GİB'e gönderim (MOCK)
        submissionRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.SUBMITTED);

        // 6) GİB durum sorgusu → onaylandı (berat KABUL - içerik denetimi DEĞİL, spec §34)
        var status = gibStatusService.check(COMPANY, jan.getId(), 1L, "s" + (seq++), "sc" + (seq++));
        assertThat(status.approved()).isTrue();
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.GIB_APPROVED);
        assertThat(beratRepository.findByPeriodId(jan.getId())).allSatisfy(b -> {
            assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.GIB_APPROVED);
            assertThat(b.getGibApprovedBeratHash()).isNotNull();
        });

        // 7) arşivle + bütünlük doğrula
        var arch = archiveService.archive(COMPANY, jan.getId(), 1L, "a" + (seq++), "ac" + (seq++));
        assertThat(arch.primaryCopies()).isPositive();
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.ARCHIVED);
        var integrity = archiveService.verifyIntegrity(COMPANY, jan.getId());
        assertThat(integrity.mismatch()).isZero();
        assertThat(integrity.missing()).isZero();
        assertThat(integrity.ok()).isPositive();

        // değişmez iz: tüm hayati geçişler edefter_state_transitions'ta sıralı
        var chain = transitionRepository.findByPeriodIdOrderByIdAsc(jan.getId()).stream()
                .map(t -> t.getToState()).toList();
        assertThat(chain).containsSubsequence(
                EdefterState.PRECHECK_RUNNING, EdefterState.PRECHECK_PASSED,
                EdefterState.LOCKED, EdefterState.GENERATED, EdefterState.SIGNED,
                EdefterState.SUBMITTED, EdefterState.GIB_APPROVED, EdefterState.ARCHIVED);
        assertThat(EdefterState.ARCHIVED.isTerminal()).isTrue();
    }

    // ═══════════════════════════════════ NEGATİF MATRİS (§75) ════════════════════════════════

    @Test
    void n1_unbalancedJournal_precheckFails_andNumberingRefused() {
        int year = 2111;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        JournalEntry e = new JournalEntry();
        e.setCompanyId(COMPANY);
        e.setEntryNumber("F11N-" + (seq++));
        e.setEntryDate(LocalDate.of(year, 1, 6));
        e.setStatus(JournalStatus.POSTED);
        e.setCreatedAt(LocalDateTime.of(year, 1, 6, 9, 0));
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode("100.01");
        d.setDebit(new BigDecimal("100.00"));
        e.addLine(d);
        JournalEntryLine c = new JournalEntryLine();
        c.setAccountCode("600.01");
        c.setCredit(new BigDecimal("90.00")); // DENGESİZ (AUD-002)
        e.addLine(c);
        journalEntryRepository.saveAndFlush(e);

        realPrecheck(jan);
        assertThat(periodRepository.findById(jan.getId()).orElseThrow().getStatus())
                .isEqualTo(EdefterState.PRECHECK_FAILED);

        assertThatThrownBy(() -> numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "x", "y"))
                .isInstanceOf(EdefterException.class);
    }

    @Test
    void n2_numberingWithoutPrecheckPassed_refused() {
        int year = 2112;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        // DRAFT durumunda doğrudan numaralandırma
        assertThatThrownBy(() -> numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "x", "y"))
                .isInstanceOf(EdefterException.class);
    }

    @Test
    void n3_monthSkipped_secondPeriodBeforeFirstNumbered_refused() {
        int year = 2113;
        FiscalYear fy = fiscalYear(year);
        List<EdefterPeriod> periods = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        EdefterPeriod feb = periods.get(1);
        balancedEntries(year, 2, 1);
        realPrecheck(feb);

        assertThatThrownBy(() -> numberingEngine.numberAndLock(COMPANY, feb.getId(), 1L, "x", "y"))
                .isInstanceOf(EdefterException.class)
                .satisfies(ex -> assertThat(((EdefterException) ex).getCode())
                        .isEqualTo("EARLIER_PERIOD_NOT_NUMBERED"));
    }

    @Test
    void n4_lockedJournalEntry_modificationBlockedByDbTrigger() {
        int year = 2114;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        realPrecheck(jan);
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));

        JournalEntry locked = journalEntryRepository
                .findByEdefterPeriodIdOrderByEdefterJournalNumberAsc(jan.getId()).get(0);
        locked.getLines().get(0).setDebit(new BigDecimal("999.00"));
        assertThatThrownBy(() -> journalEntryRepository.saveAndFlush(locked))
                .isInstanceOf(Exception.class);
    }

    @Test
    void n5_generateBeforeLocked_refused() {
        int year = 2115;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        realPrecheck(jan); // PRECHECK_PASSED - henüz LOCKED değil

        assertThatThrownBy(() -> generationRunner.run(
                transientJob(jan.getId(), EdefterJobOperation.EDEFTER_GENERATION), Map.of()))
                .isInstanceOf(EdefterException.class);
    }

    @Test
    void n6_signBeforeGenerated_refused() throws Exception {
        int year = 2116;
        activateEdefterIntegration();
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        realPrecheck(jan);
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));
        // LOCKED - henüz GENERATED değil

        assertThatThrownBy(() -> signingRunner.run(
                transientJob(jan.getId(), EdefterJobOperation.EDEFTER_SIGNING), Map.of()))
                .isInstanceOf(EdefterException.class);
    }

    @Test
    void n7_submitBeforeSigned_refused() throws Exception {
        int year = 2117;
        activateEdefterIntegration();
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        realPrecheck(jan);
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));
        generationRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_GENERATION), Map.of());
        // GENERATED - henüz SIGNED değil

        assertThatThrownBy(() -> submissionRunner.run(
                transientJob(jan.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of()))
                .isInstanceOf(EdefterException.class);
    }

    @Test
    void n8_archiveBeforeGibApproved_refused() {
        int year = 2118;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        realPrecheck(jan);
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));

        assertThatThrownBy(() -> archiveService.archive(COMPANY, jan.getId(), 1L, "a", "c"))
                .isInstanceOf(EdefterException.class);
    }

    @Test
    void n9_preferenceChangeAfterLock_refused() {
        int year = 2119;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 1);
        realPrecheck(jan);
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));

        assertThatThrownBy(() -> periodService.changeUploadPreference(
                COMPANY, 1L, fy.getId(), UploadPreference.TAX_PERIOD_BASED, null))
                .isInstanceOf(EdefterException.class)
                .satisfies(ex -> assertThat(((EdefterException) ex).getCode())
                        .isEqualTo("PREFERENCE_CHANGE_NOT_ALLOWED"));
    }

    @Test
    void n10_invalidStateJump_rejectedByTransitionService() {
        int year = 2120;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        EdefterPeriod fresh = periodRepository.findById(jan.getId()).orElseThrow();

        assertThatThrownBy(() -> stateTransitionService.transition(
                fresh, EdefterState.ARCHIVED, 1L, "illegal", null, null))
                .isInstanceOf(EdefterException.class)
                .satisfies(ex -> assertThat(((EdefterException) ex).getCode())
                        .isEqualTo("INVALID_STATE_TRANSITION"));
        assertThat(EdefterState.DRAFT.canTransitionTo(EdefterState.ARCHIVED)).isFalse();
    }

    @Test
    void n11_tamperedArchiveFile_detectedAsMismatch() throws Exception {
        activateEdefterIntegration();
        int year = 2121;
        FiscalYear fy = fiscalYear(year);
        EdefterPeriod jan = periodService.enableEdefter(
                COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        balancedEntries(year, 1, 2);
        realPrecheck(jan);
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));
        generationRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_GENERATION), Map.of());
        signingRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_SIGNING), Map.of());
        submissionRunner.run(transientJob(jan.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        gibStatusService.check(COMPANY, jan.getId(), 1L, "s" + (seq++), "sc" + (seq++));
        archiveService.archive(COMPANY, jan.getId(), 1L, "a" + (seq++), "ac" + (seq++));

        // arşivlenmiş bir dosyayı diskte boz
        var rec = archiveRepository.findByPeriodId(jan.getId()).get(0);
        Path tampered = Path.of(STORAGE_ROOT).resolve(rec.getStorageKey());
        Files.writeString(tampered, "TAMPERED-CONTENT");

        var integrity = archiveService.verifyIntegrity(COMPANY, jan.getId());
        assertThat(integrity.mismatch()).isPositive();
        assertThat(archiveRepository.findById(rec.getId()).orElseThrow().getLastVerifyResult())
                .isEqualTo(ArchiveVerifyResult.MISMATCH);
    }

}
