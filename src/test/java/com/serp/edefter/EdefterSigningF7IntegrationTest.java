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
import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.domain.edefter.EdefterEnums.UploadPreference;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterGenerationService;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterSigningRunner;
import com.serp.service.edefter.EdefterSigningService;
import com.serp.service.edefter.EdefterStateTransitionService;
import com.serp.service.edefter.SignerProvider;
import com.serp.service.edefter.SignerProviderRegistry;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - imza soyutlaması (spec §24-26).
 *
 * <p>bkz. kullanıcı talebi ("Entegrasyonlar ekranı, veri tekrarı olmasın") - yapılandırma artık
 * {@code system_parameters}/{@code edefter_secrets} DEĞİL, {@code integration_configs}
 * ({@code IntegrationCategory.EDEFTER}) üzerinden - bu testler de o yolu kullanır (gerçek
 * {@link IntegratorSignerProvider} HTTP çağrısı, yerel {@link HttpServer} ile).
 *
 * <p>KAPSAM: NOT_CONFIGURED sağlayıcı → SIGNER_NOT_CONFIGURED; registry aktif entegrasyona göre
 * seçim yapar; imza yapılandırılmadıysa runner → SIGNING_FAILED; gerçek (yerel HTTP sunucu)
 * entegratör → edefter_signatures'a HASH ≠ SIGNATURE ≠ CERT AYRI + berat SIGNED + dönem SIGNED.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "edefter.storage.root=target/edefter-test-storage")
class EdefterSigningF7IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired SignerProviderRegistry signerRegistry;
    @Autowired EdefterSigningService signingService;
    @Autowired EdefterSigningRunner signingRunner;
    @Autowired EdefterSignatureRepository signatureRepository;
    @Autowired EdefterBeratRepository beratRepository;
    @Autowired EdefterPeriodService periodService;
    @Autowired EdefterNumberingEngine numberingEngine;
    @Autowired EdefterGenerationService generationService;
    @Autowired EdefterStateTransitionService stateTransitionService;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;
    @Autowired JournalEntryRepository journalEntryRepository;
    @Autowired IntegrationConfigService integrationConfigService;
    @Autowired com.serp.repository.edefter.EdefterArtifactRepository artifactRepository;

    private long seq = System.nanoTime() % 100000;
    private HttpServer signServer;

    @AfterEach
    void stopServer() {
        if (signServer != null) {
            signServer.stop(0);
        }
    }

    /** bkz. sınıf yorumu - gerçek {@code IntegratorSignerProvider} HTTP çağrısını yerel bir
     * sahte "entegratör" sunucusuna yönlendirir (webhook testlerindeki AYNI desen). */
    private void activateEdefterIntegration() throws Exception {
        signServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        signServer.createContext("/sign", exchange -> {
            String resp = "{\"signatureValue\":\"FAKE-SIGNATURE-BLOB\",\"signatureFormat\":\"XAdES-BES\","
                    + "\"algorithm\":\"SHA256withRSA\",\"certificate\":{\"serial\":\"FAKE-CERT-01\","
                    + "\"subject\":\"CN=DEMO TICARET AS\",\"validFrom\":\"2025-01-01\",\"validTo\":\"2030-01-01\"}}";
            byte[] body = resp.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        signServer.start();
        int port = signServer.getAddress().getPort();

        var dto = new IntegrationConfigDto();
        dto.setProviderCode("EDEFTER_INTEGRATOR");
        dto.setName("Test e-Defter Entegratörü " + (seq++));
        dto.setActive(true);
        dto.setTestMode(true);
        dto.setValues(Map.of(
                "signEndpoint", "http://localhost:" + port + "/sign",
                "signingToken", "test-signing-token",
                "submitEndpoint", "http://localhost:" + port + "/submit",
                "submissionToken", "test-submission-token"));
        integrationConfigService.create(COMPANY, 1L, dto);
    }

    private EdefterPeriod generatedPeriod(int year) {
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
            e.setEntryNumber("F7-" + (seq++));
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
        return periodRepository.findById(jan.getId()).orElseThrow();
    }

    // ═══════════════════════════════════════════════════════════════════════

    @Autowired com.serp.repository.CompanyRepository companyRepositoryForProfile;

    @org.junit.jupiter.api.BeforeEach
    void completeEdefterProfile() {
        EdefterTestProfile.complete(companyRepositoryForProfile);
    }

    @Test
    void notConfiguredProvider_isDefault_andRejectsSign() {
        SignerProvider p = signerRegistry.resolve(COMPANY);
        assertThat(p.type()).isEqualTo(SignerProviderType.NOT_CONFIGURED);
        assertThat(p.isConfigured(COMPANY)).isFalse();
        assertThatThrownBy(() -> p.sign(new SignerProvider.SignRequest(COMPANY, 1L, "JOURNAL_BERAT", new byte[]{1}, "hash")))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("SIGNER_NOT_CONFIGURED"));
    }

    @Test
    void registry_resolvesIntegrator_whenEdefterIntegrationActive() throws Exception {
        activateEdefterIntegration();
        assertThat(signerRegistry.resolve(COMPANY).type()).isEqualTo(SignerProviderType.INTEGRATOR);
    }

    @Test
    void signingRunner_notConfigured_movesPeriodToSigningFailed() {
        EdefterPeriod p = generatedPeriod(2080);

        EdefterJob job = job(p.getId());
        assertThatThrownBy(() -> signingRunner.run(job, Map.of())).isInstanceOf(EdefterException.class);
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNING_FAILED);
    }

    @Test
    void signing_withActiveEdefterIntegration_writesSeparateHashSignatureCert_andMarksSigned() throws Exception {
        activateEdefterIntegration();
        EdefterPeriod p = generatedPeriod(2081);

        var r = signingRunner.run(job(p.getId()), Map.of());
        assertThat(r).contains("signed 2 berat");

        var sigs = signatureRepository.findAll().stream()
                .filter(s -> p.getId().equals(s.getPeriodId())).toList();
        assertThat(sigs).hasSize(2).allSatisfy(s -> {
            assertThat(s.getSha256Hash()).hasSize(64);
            assertThat(s.getSignatureValue()).isEqualTo("FAKE-SIGNATURE-BLOB").isNotEqualTo(s.getSha256Hash());
            assertThat(s.getCertificateSerial()).isEqualTo("FAKE-CERT-01");
            assertThat(s.getSignerProvider()).isEqualTo(SignerProviderType.INTEGRATOR);
        });

        assertThat(beratRepository.findByPeriodId(p.getId())).allSatisfy(b ->
                assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.SIGNED));
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNED);
    }

    private void activateLocalPkcs12(String password) {
        var dto = new IntegrationConfigDto();
        dto.setProviderCode("EDEFTER_LOCAL_PKCS12");
        dto.setName("Test yerel imza " + (seq++));
        dto.setActive(true);
        dto.setTestMode(true);
        dto.setValues(Map.of(
                "pkcs12Path", java.nio.file.Paths.get("src/test/resources/edefter/test-signer.p12").toAbsolutePath().toString(),
                "pkcs12Password", password));
        integrationConfigService.create(COMPANY, 1L, dto);
    }

    @Test
    void localPkcs12_signsDefterAndBerat_asCompliantSignedArtifacts() {
        activateLocalPkcs12("testpass");
        assertThat(signerRegistry.resolve(COMPANY).type()).isEqualTo(SignerProviderType.LOCAL_PKCS12);
        EdefterPeriod p = generatedPeriod(2082);

        var r = signingRunner.run(job(p.getId()), Map.of());

        assertThat(r).contains("signed 2");
        var arts = artifactRepository.findByPeriodIdOrderByArtifactTypeAscPartNumberAsc(p.getId()).stream()
                .map(a -> a.getArtifactType().name()).toList();
        assertThat(arts).contains("JOURNAL_XML_SIGNED", "GENERAL_LEDGER_XML_SIGNED", "JOURNAL_BERAT_SIGNED", "GENERAL_LEDGER_BERAT_SIGNED", "DEFTER_RAPORU", "DEFTER_RAPORU_SIGNED");
        var sigs = signatureRepository.findAll().stream().filter(x -> p.getId().equals(x.getPeriodId())).toList();
        assertThat(sigs).hasSize(2).allSatisfy(x -> {
            assertThat(x.getSignatureFormat()).isEqualTo("XAdES-BES-ENVELOPED");
            assertThat(x.getSignerProvider()).isEqualTo(SignerProviderType.LOCAL_PKCS12);
            assertThat(x.getCertificateSubject()).contains("Test Mali Muhur");
        });
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNED);
    }

    @Test
    void localPkcs12_wrongPassword_failsWithReadableError() {
        activateLocalPkcs12("yanlis");
        EdefterPeriod p = generatedPeriod(2083);
        assertThatThrownBy(() -> signingRunner.run(job(p.getId()), Map.of()))
                .isInstanceOf(EdefterException.class).hasMessageContaining("PKCS#12");
    }

    private EdefterJob job(Long periodId) {
        EdefterJob j = new EdefterJob();
        j.setJobId(UUID.randomUUID().toString());
        j.setCompanyId(COMPANY);
        j.setPeriodId(periodId);
        j.setOperation(EdefterJobOperation.EDEFTER_SIGNING);
        j.setIdempotencyKey("k-" + (seq++));
        j.setCorrelationId("c-" + (seq++));
        j.setCreatedBy(1L);
        return j;
    }
}
