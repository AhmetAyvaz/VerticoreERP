package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.ArchiveCopyType;
import com.serp.domain.edefter.EdefterEnums.ArchiveVerifyResult;
import com.serp.domain.edefter.EdefterEnums.CorrectionStatus;
import com.serp.domain.edefter.EdefterEnums.CorrectionType;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterCorrectionCase;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.edefter.EdefterArchiveRecordRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.edefter.EdefterArchiveRunner;
import com.serp.service.edefter.EdefterArchiveService;
import com.serp.service.edefter.EdefterCorrectionService;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterGenerationService;
import com.serp.service.edefter.EdefterGibStatusService;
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
 * bkz. PROGRESS madde 127 FAZ 9 - arşiv + bütünlük + düzeltme (spec §39-44).
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "edefter.storage.root=target/edefter-test-storage")
class EdefterArchiveF9IntegrationTest {

    private static final Long COMPANY = 1L;
    private static final String STORAGE_ROOT = "target/edefter-test-storage";

    @Autowired EdefterArchiveService archiveService;
    @Autowired EdefterArchiveRunner archiveRunner;
    @Autowired EdefterCorrectionService correctionService;
    @Autowired EdefterGibStatusService gibStatusService;
    @Autowired EdefterSubmissionRunner submissionRunner;
    @Autowired EdefterSigningRunner signingRunner;
    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterGenerationService generationService;
    @Autowired EdefterStateTransitionService stateTransitionService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired EdefterArchiveRecordRepository archiveRepository;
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
     * yerel bir sahte "entegratör" sunucusuna yönlendirir (F7/F8 ile AYNI desen). */
    private void activateEdefterIntegration() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/sign", exchange -> respond(exchange, 200,
                "{\"signatureValue\":\"SIG\",\"signatureFormat\":\"XAdES-BES\",\"algorithm\":\"SHA256withRSA\","
                        + "\"certificate\":{\"serial\":\"CERT-1\",\"subject\":\"CN=DEMO\",\"validFrom\":\"2025-01-01\",\"validTo\":\"2030-01-01\"}}"));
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

    /** Tam zincir → GIB_APPROVED dönem. jan (numaralı) + feb (numaralanmamış, düzeltme için). */
    private EdefterPeriod approvedJanuary(int year) throws Exception {
        activateEdefterIntegration();
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        List<EdefterPeriod> periods = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null);
        EdefterPeriod jan = periods.get(0);
        jan.setStatus(EdefterState.PRECHECK_PASSED);
        periodRepository.saveAndFlush(jan);
        for (int i = 0; i < 2; i++) {
            JournalEntry e = new JournalEntry();
            e.setCompanyId(COMPANY);
            e.setEntryNumber("F9-" + (seq++));
            e.setEntryDate(LocalDate.of(year, 1, 5 + i));
            e.setStatus(JournalStatus.POSTED);
            e.setCreatedAt(LocalDateTime.of(year, 1, 5 + i, 9, 0));
            JournalEntryLine d = new JournalEntryLine();
            d.setAccountCode("100.01");
            d.setDebit(new BigDecimal("100.00"));
            e.addLine(d);
            JournalEntryLine c = new JournalEntryLine();
            c.setAccountCode("600.01");
            c.setCredit(new BigDecimal("100.00"));
            e.addLine(c);
            journalEntryRepository.saveAndFlush(e);
        }
        numberingEngine.numberAndLock(COMPANY, jan.getId(), 1L, "n" + (seq++), "c" + (seq++));
        EdefterPeriod locked = periodRepository.findById(jan.getId()).orElseThrow();
        stateTransitionService.transition(locked, EdefterState.GENERATING, 1L, "t", null, null);
        generationService.generate(COMPANY, jan.getId(), 1L, "g" + (seq++), "gc" + (seq++));
        signingRunner.run(job(jan.getId(), EdefterJobOperation.EDEFTER_SIGNING), Map.of());
        submissionRunner.run(job(jan.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        gibStatusService.check(COMPANY, jan.getId(), 1L, "s" + (seq++), "sc" + (seq++));
        return periodRepository.findById(jan.getId()).orElseThrow();
    }

    private EdefterJob job(Long periodId, EdefterJobOperation op) {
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

    // ═══════════════════════════════════════════════════════════════════════

    @Autowired com.serp.repository.CompanyRepository companyRepositoryForProfile;

    @org.junit.jupiter.api.BeforeEach
    void completeEdefterProfile() {
        EdefterTestProfile.complete(companyRepositoryForProfile);
    }

    @Test
    void archive_createsPrimaryRecords_withRetention_thenArchived() throws Exception {
        EdefterPeriod p = approvedJanuary(3010);
        assertThat(p.getStatus()).isEqualTo(EdefterState.GIB_APPROVED);

        var r = archiveService.archive(COMPANY, p.getId(), 1L, "j", "c");
        assertThat(r.primaryCopies()).isPositive();
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.ARCHIVED);

        var records = archiveRepository.findByPeriodId(p.getId());
        assertThat(records).isNotEmpty().allSatisfy(rec -> {
            assertThat(rec.getCopyType()).isEqualTo(ArchiveCopyType.PRIMARY);
            assertThat(rec.getSha256Hash()).hasSize(64);
            assertThat(rec.getRetentionPolicy()).isEqualTo("STATUTORY_10Y");
            assertThat(rec.getRetainUntil()).isEqualTo(p.getEndDate().plusYears(10));
            assertThat(rec.getLastVerifyResult()).isEqualTo(ArchiveVerifyResult.OK);
        });
    }

    @Test
    void archive_withSecondaryRoot_createsSecondaryCopies() throws Exception {
        setParam("EDEFTER_SECONDARY_STORAGE_ROOT", "target/edefter-test-secondary");
        EdefterPeriod p = approvedJanuary(3011);
        var r = archiveService.archive(COMPANY, p.getId(), 1L, "j", "c");
        assertThat(r.secondaryCopies()).isPositive();
        assertThat(archiveRepository.findByPeriodId(p.getId()))
                .anySatisfy(rec -> assertThat(rec.getCopyType()).isEqualTo(ArchiveCopyType.SECONDARY));
    }

    @Test
    void verifyIntegrity_afterArchive_allOk() throws Exception {
        EdefterPeriod p = approvedJanuary(3012);
        archiveService.archive(COMPANY, p.getId(), 1L, "j", "c");
        var report = archiveService.verifyIntegrity(COMPANY, p.getId());
        assertThat(report.mismatch()).isZero();
        assertThat(report.missing()).isZero();
        assertThat(report.ok()).isEqualTo(report.checked());
    }

    @Test
    void verifyIntegrity_tamperedFile_detectsMismatch() throws Exception {
        EdefterPeriod p = approvedJanuary(3013);
        archiveService.archive(COMPANY, p.getId(), 1L, "j", "c");
        var rec = archiveRepository.findByPeriodId(p.getId()).get(0);

        Path tampered = Path.of(STORAGE_ROOT).resolve(rec.getStorageKey());
        Files.writeString(tampered, "<tampered/>");

        var report = archiveService.verifyIntegrity(COMPANY, p.getId());
        assertThat(report.mismatch()).isGreaterThanOrEqualTo(1);
        assertThat(archiveRepository.findById(rec.getId()).orElseThrow().getLastVerifyResult())
                .isEqualTo(ArchiveVerifyResult.MISMATCH);
    }

    @Test
    void verifyIntegrity_missingFile_detectsMissing() throws Exception {
        EdefterPeriod p = approvedJanuary(3014);
        archiveService.archive(COMPANY, p.getId(), 1L, "j", "c");
        var rec = archiveRepository.findByPeriodId(p.getId()).get(0);
        Files.deleteIfExists(Path.of(STORAGE_ROOT).resolve(rec.getStorageKey()));

        var report = archiveService.verifyIntegrity(COMPANY, p.getId());
        assertThat(report.missing()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void archiveRunner_gibApproved_toArchived() throws Exception {
        EdefterPeriod p = approvedJanuary(3015);
        String summary = archiveRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_ARCHIVE), Map.of());
        assertThat(summary).contains("primary=");
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.ARCHIVED);
    }

    @Test
    void correction_onLockedPeriod_reversal_flow() throws Exception {
        EdefterPeriod jan = approvedJanuary(3016);
        // orijinal fiş (numaralı, kilitli)
        JournalEntry original = journalEntryRepository.findByEdefterPeriodIdOrderByEdefterJournalNumberAsc(jan.getId()).get(0);

        EdefterCorrectionCase c = correctionService.createCase(COMPANY, 1L, jan.getId(), original.getId(),
                CorrectionType.REVERSAL, "Yanlış hesaba kayıt");
        assertThat(c.getStatus()).isEqualTo(CorrectionStatus.DRAFT);

        c = correctionService.approve(COMPANY, 1L, c.getId());
        assertThat(c.getStatus()).isEqualTo(CorrectionStatus.APPROVED);

        c = correctionService.apply(COMPANY, 1L, c.getId(), null, null);
        assertThat(c.getStatus()).isEqualTo(CorrectionStatus.APPLIED);
        assertThat(c.getCorrectiveJournalEntryId()).isNotNull();

        JournalEntry reversal = journalEntryRepository.findById(c.getCorrectiveJournalEntryId()).orElseThrow();
        assertThat(reversal.getReversalOfEntryId()).isEqualTo(original.getId());
        // Borç/Alacak yer değiştirmiş
        assertThat(reversal.getLines()).anySatisfy(l -> {
            if (l.getAccountCode().equals("100.01")) {
                assertThat(l.getCredit()).isEqualByComparingTo("100.00");
                assertThat(l.getDebit()).isEqualByComparingTo("0");
            }
        });
        // düzeltici dönem = Şubat (kilitli değil)
        EdefterPeriod feb = periodRepository.findById(c.getCorrectivePeriodId()).orElseThrow();
        assertThat(feb.getPeriodMonth()).isEqualTo(2);
    }

    @Test
    void correction_onNonLockedPeriod_rejected() {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(3017, 1, 1));
        fy.setEndDate(LocalDate.of(3017, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(3017);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        EdefterPeriod jan = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);

        assertThatThrownBy(() -> correctionService.createCase(COMPANY, 1L, jan.getId(), null,
                CorrectionType.ADJUSTMENT, "test"))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("CORRECTION_NOT_ALLOWED"));
    }
}
