package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalStatus;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterBeratStatus;
import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterEnums.EdefterSubmissionStatus;
import com.serp.domain.edefter.EdefterEnums.SubmissionErrorClass;
import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterSubmissionRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterGenerationService;
import com.serp.service.edefter.EdefterGibStatusService;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterSigningRunner;
import com.serp.service.edefter.EdefterSubmissionRunner;
import com.serp.service.edefter.EdefterSubmissionService;
import com.serp.service.edefter.EdefterStateTransitionService;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.web.dto.IntegrationConfigDto;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - GİB gönderim motoru (spec §30-35).
 *
 * <p>bkz. kullanıcı talebi ("Entegrasyonlar ekranı, veri tekrarı olmasın") - yapılandırma artık
 * {@code system_parameters} DEĞİL, {@code integration_configs} ({@code IntegrationCategory.
 * EDEFTER}) üzerinden; bu testler GERÇEK {@code IntegratorSignerProvider}/
 * {@code IntegratorSubmissionProvider} HTTP çağrılarını yerel bir sahte "entegratör" sunucusuna
 * ({@link HttpServer}) yönlendirir - davranış (başarı/geçici hata/kalıcı red) sunucunun
 * {@code submitBehavior} alanıyla kontrol edilir.
 *
 * <p>KAPSAM: NOT_CONFIGURED → geri SIGNED; başarılı gönderim → SUBMITTED + submission + berat
 * SUBMITTED; idempotency (aynı berat seti tekrar → ALREADY_SUBMITTED); transient hata → SIGNED +
 * submission FAILED/TRANSIENT + retry sayacı; permanent red → GIB_REJECTED; durum sorgusu
 * onaylı → GIB_APPROVED + berat GIB_APPROVED + hash.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "edefter.storage.root=target/edefter-test-storage")
class EdefterSubmissionF8IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterSubmissionService submissionService;
    @Autowired EdefterSubmissionRunner submissionRunner;
    @Autowired EdefterGibStatusService gibStatusService;
    @Autowired EdefterSigningRunner signingRunner;
    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterGenerationService generationService;
    @Autowired EdefterStateTransitionService stateTransitionService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired EdefterSubmissionRepository submissionRepository;
    @Autowired EdefterBeratRepository beratRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired IntegrationConfigService integrationConfigService;

    private long seq = System.nanoTime() % 100000;
    private HttpServer server;
    /** Test başına /submit yanıtını kontrol eder - varsayılan: HTTP 200 kabul. */
    private volatile Supplier<String[]> submitBehavior = () -> new String[]{"200", "{\"accepted\":true,\"gibReference\":\"REF\",\"gibSubmissionId\":\"SUB\",\"message\":\"ok\"}"};

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
        submitBehavior = () -> new String[]{"200", "{\"accepted\":true,\"gibReference\":\"REF\",\"gibSubmissionId\":\"SUB\",\"message\":\"ok\"}"};
    }

    /** bkz. sınıf yorumu - {@code /sign} sabit başarı döner, {@code /submit} davranışı
     * {@link #submitBehavior}'dan, {@code /status} sabit "onaylandı" döner. */
    private String activateEdefterIntegration() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/sign", exchange -> {
            String resp = "{\"signatureValue\":\"SIG\",\"signatureFormat\":\"XAdES-BES\",\"algorithm\":\"SHA256withRSA\","
                    + "\"certificate\":{\"serial\":\"CERT-1\",\"subject\":\"CN=DEMO\",\"validFrom\":\"2025-01-01\",\"validTo\":\"2030-01-01\"}}";
            respond(exchange, 200, resp);
        });
        server.createContext("/submit", exchange -> {
            String[] b = submitBehavior.get();
            respond(exchange, Integer.parseInt(b[0]), b[1]);
        });
        server.createContext("/status", exchange -> {
            respond(exchange, 200, "{\"state\":\"APPROVED\",\"gibReference\":\"REF\",\"message\":\"onaylandı\"}");
        });
        server.start();
        int port = server.getAddress().getPort();
        String base = "http://localhost:" + port;

        var dto = new IntegrationConfigDto();
        dto.setProviderCode("EDEFTER_INTEGRATOR");
        dto.setName("Test e-Defter Entegratörü " + (seq++));
        dto.setActive(true);
        dto.setTestMode(true);
        dto.setValues(Map.of(
                "signEndpoint", base + "/sign",
                "signingToken", "test-signing-token",
                "submitEndpoint", base + "/submit",
                "submissionToken", "test-submission-token",
                "statusEndpoint", base + "/status"));
        integrationConfigService.create(COMPANY, 1L, dto);
        return base;
    }

    private void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, b.length);
        exchange.getResponseBody().write(b);
        exchange.close();
    }

    /** enable → precheck-pass → number → generate → sign (yerel sahte sunucu) → SIGNED dönem. */
    private EdefterPeriod signedPeriod(int year) throws Exception {
        activateEdefterIntegration();
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fy.setYear(year);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        EdefterPeriod jan = periodService.enableEdefter(COMPANY, 1L, fy.getId(), null, UploadPreference.MONTHLY, null).get(0);
        jan.setStatus(EdefterState.PRECHECK_PASSED);
        periodRepository.saveAndFlush(jan);
        for (int i = 0; i < 2; i++) {
            JournalEntry e = new JournalEntry();
            e.setCompanyId(COMPANY);
            e.setEntryNumber("F8-" + (seq++));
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
    void submit_notConfigured_returnsToSigned() {
        // aktif e-Defter entegrasyonu YOK (activateEdefterIntegration çağrılmadı) - ama SIGNED'a
        // ulaşmak için yine de geçici bir entegrasyonla imzalayıp SONRA pasife alalım.
        EdefterPeriod p = trySignedPeriodThenDeactivate(2090);
        assertThat(p.getStatus()).isEqualTo(EdefterState.SIGNED);

        assertThatThrownBy(() -> submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of()))
                .isInstanceOf(EdefterException.class);
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNED);
    }

    private EdefterPeriod trySignedPeriodThenDeactivate(int year) throws RuntimeException {
        try {
            EdefterPeriod p = signedPeriod(year);
            // entegrasyonu pasife al - artık SubmissionProviderRegistry NOT_CONFIGURED dönmeli.
            integrationConfigService.list(COMPANY).stream()
                    .filter(c -> "EDEFTER_INTEGRATOR".equals(c.getProviderCode()))
                    .forEach(c -> {
                        var upd = new IntegrationConfigDto();
                        upd.setActive(false);
                        upd.setVersion(c.getVersion());
                        integrationConfigService.update(COMPANY, 1L, c.getId(), upd);
                    });
            return periodRepository.findById(p.getId()).orElseThrow();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void submit_configuredIntegrator_reachesSubmitted_withSubmissionRow() throws Exception {
        EdefterPeriod p = signedPeriod(2091);

        String summary = submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        assertThat(summary).contains("outcome=SUBMITTED");

        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(re.getStatus()).isEqualTo(EdefterState.SUBMITTED);
        assertThat(re.getSubmissionId()).isNotNull();
        var sub = submissionRepository.findById(re.getSubmissionId()).orElseThrow();
        assertThat(sub.getStatus()).isEqualTo(EdefterSubmissionStatus.SUBMITTED);
        assertThat(sub.getGibReference()).isEqualTo("REF");
        assertThat(sub.getProvider()).isEqualTo(SubmissionProviderType.PRIVATE_INTEGRATOR);
        assertThat(beratRepository.findByPeriodId(p.getId())).allSatisfy(b ->
                assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.SUBMITTED));
    }

    @Test
    void submit_idempotent_secondCallReturnsAlreadySubmitted() throws Exception {
        EdefterPeriod p = signedPeriod(2092);
        stateTransitionService.transition(p, EdefterState.SUBMITTING, 1L, "t", null, null);
        var r1 = submissionService.submit(COMPANY, p.getId(), 1L, "j1", "c1");
        assertThat(r1.outcome()).isEqualTo(EdefterSubmissionService.Outcome.SUBMITTED);

        // Idempotency branch'ini izole test et: dönem durumunu test-hack ile SUBMITTING'e zorla
        // (SUBMITTED→SUBMITTING state grafiğinde YOK; gerçek retry senaryosu aynı job içindir).
        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        re.setStatus(EdefterState.SUBMITTING);
        periodRepository.saveAndFlush(re);
        long subCountBefore = submissionRepository.count();

        var r2 = submissionService.submit(COMPANY, re.getId(), 1L, "j2", "c2");
        assertThat(r2.outcome()).isEqualTo(EdefterSubmissionService.Outcome.ALREADY_SUBMITTED);
        assertThat(r2.submissionId()).isEqualTo(r1.submissionId());
        assertThat(submissionRepository.count()).isEqualTo(subCountBefore); // YENİ submission YOK
    }

    @Test
    void submit_transientFailure_returnsToSigned_recordsRetryAndClass() throws Exception {
        EdefterPeriod p = signedPeriod(2093);
        submitBehavior = () -> new String[]{"503", "{}"};

        assertThatThrownBy(() -> submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of()))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("SUBMISSION_TRANSIENT_FAILURE"));

        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(re.getStatus()).isEqualTo(EdefterState.SIGNED); // yeniden denenebilir
        var sub = submissionRepository.findById(re.getSubmissionId()).orElseThrow();
        assertThat(sub.getStatus()).isEqualTo(EdefterSubmissionStatus.FAILED);
        assertThat(sub.getLastErrorClass()).isEqualTo(SubmissionErrorClass.TRANSIENT);
        assertThat(sub.getRetryCount()).isEqualTo(1);
    }

    @Test
    void submit_permanentReject_reachesGibRejected() throws Exception {
        EdefterPeriod p = signedPeriod(2094);
        submitBehavior = () -> new String[]{"400", "{\"errorCode\":\"SCHEMA_INVALID\",\"errorMessage\":\"berat şeması geçersiz\"}"};

        String summary = submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        assertThat(summary).contains("outcome=GIB_REJECTED");
        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(re.getStatus()).isEqualTo(EdefterState.GIB_REJECTED);
        var sub = submissionRepository.findById(re.getSubmissionId()).orElseThrow();
        assertThat(sub.getStatus()).isEqualTo(EdefterSubmissionStatus.GIB_REJECTED);
        assertThat(sub.getLastErrorClass()).isEqualTo(SubmissionErrorClass.PERMANENT);
    }

    @Test
    void gibStatusCheck_approved_movesToGibApproved_withApprovedBeratHash() throws Exception {
        EdefterPeriod p = signedPeriod(2095);
        submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());

        var r = gibStatusService.check(COMPANY, p.getId(), 1L, "j", "c");
        assertThat(r.state()).isEqualTo("GIB_APPROVED");
        assertThat(r.approved()).isTrue();

        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(re.getStatus()).isEqualTo(EdefterState.GIB_APPROVED);
        assertThat(beratRepository.findByPeriodId(p.getId())).allSatisfy(b -> {
            assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.GIB_APPROVED);
            assertThat(b.getGibApprovedBeratHash()).isNotNull();
        });
        // GIB_APPROVED → ARCHIVING geçişi mümkün
        assertThat(EdefterState.GIB_APPROVED.canTransitionTo(EdefterState.ARCHIVING)).isTrue();
    }
}
