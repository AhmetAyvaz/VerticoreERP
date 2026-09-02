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
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.edefter.EdefterBeratRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.repository.edefter.EdefterSecretRepository;
import com.serp.repository.edefter.EdefterSignatureRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterGenerationService;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterSecretService;
import com.serp.service.edefter.EdefterSigningRunner;
import com.serp.service.edefter.EdefterSigningService;
import com.serp.service.edefter.EdefterStateTransitionService;
import com.serp.service.edefter.SignerProvider;
import com.serp.service.edefter.SignerProviderRegistry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - imza soyutlaması + şifreli sır deposu (spec §24-26).
 *
 * <p>KAPSAM: AES-GCM sır round-trip + DB'de plaintext YOK; NOT_CONFIGURED sağlayıcı →
 * SIGNER_NOT_CONFIGURED; registry seçimi; imza yapılandırılmadıysa runner → SIGNING_FAILED;
 * yapılandırılmış (test) sağlayıcı → edefter_signatures'a HASH ≠ SIGNATURE ≠ CERT AYRI + berat
 * SIGNED + dönem SIGNED.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "edefter.storage.root=target/edefter-test-storage")
class EdefterSigningF7IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterSecretService secretService;
    @Autowired EdefterSecretRepository secretRepository;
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
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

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

    @Test
    void secret_encryptDecryptRoundTrip_noPlaintextInDb() {
        secretService.store(COMPANY, "INTEGRATOR_SIGNING_TOKEN", "super-secret-token-123");
        assertThat(secretService.resolve(COMPANY, "INTEGRATOR_SIGNING_TOKEN")).contains("super-secret-token-123");
        assertThat(secretService.exists(COMPANY, "INTEGRATOR_SIGNING_TOKEN")).isTrue();

        var row = secretRepository.findByCompanyIdAndSecretKey(COMPANY, "INTEGRATOR_SIGNING_TOKEN").orElseThrow();
        assertThat(row.getCiphertext()).doesNotContain("super-secret-token-123");
        assertThat(row.getAlgorithm()).isEqualTo("AES-256-GCM");
        assertThat(row.getIv()).isNotBlank();

        // rotasyon (üzerine yazma)
        secretService.store(COMPANY, "INTEGRATOR_SIGNING_TOKEN", "rotated-999");
        assertThat(secretService.resolve(COMPANY, "INTEGRATOR_SIGNING_TOKEN")).contains("rotated-999");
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
    void registry_resolvesIntegrator_whenParamSet() {
        setParam("EDEFTER_SIGN_PROVIDER", "INTEGRATOR");
        assertThat(signerRegistry.resolve(COMPANY).type()).isEqualTo(SignerProviderType.INTEGRATOR);
    }

    @Test
    void signingRunner_notConfigured_movesPeriodToSigningFailed() {
        setParam("EDEFTER_SIGN_PROVIDER", "NOT_CONFIGURED");
        EdefterPeriod p = generatedPeriod(2080);

        EdefterJob job = job(p.getId());
        assertThatThrownBy(() -> signingRunner.run(job, Map.of())).isInstanceOf(EdefterException.class);
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNING_FAILED);
    }

    @Test
    void signing_withConfiguredProvider_writesSeparateHashSignatureCert_andMarksSigned() {
        setParam("EDEFTER_SIGN_PROVIDER", "LOCAL_MALI_MUHUR"); // FakeSigner (TestConfiguration)
        EdefterPeriod p = generatedPeriod(2081);

        var r = signingRunner.run(job(p.getId()), Map.of());
        assertThat(r).contains("signed 2 berat");

        var sigs = signatureRepository.findAll().stream()
                .filter(s -> p.getId().equals(s.getPeriodId())).toList();
        assertThat(sigs).hasSize(2).allSatisfy(s -> {
            assertThat(s.getSha256Hash()).hasSize(64);
            assertThat(s.getSignatureValue()).isEqualTo("FAKE-SIGNATURE-BLOB").isNotEqualTo(s.getSha256Hash());
            assertThat(s.getCertificateSerial()).isEqualTo("FAKE-CERT-01");
            assertThat(s.getSignerProvider()).isEqualTo(SignerProviderType.LOCAL_MALI_MUHUR);
        });

        assertThat(beratRepository.findByPeriodId(p.getId())).allSatisfy(b ->
                assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.SIGNED));
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNED);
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

    // ── yapılandırılmış sahte imza sağlayıcı (LOCAL_MALI_MUHUR türü - gerçek impl YOK) ──

    @TestConfiguration
    static class FakeSignerConfig {
        @Bean
        SignerProvider fakeMaliMuhurSigner() {
            return new SignerProvider() {
                @Override public SignerProviderType type() {
                    return SignerProviderType.LOCAL_MALI_MUHUR;
                }
                @Override public boolean isConfigured(Long companyId) {
                    return true;
                }
                @Override public SignResult sign(SignRequest req) {
                    return new SignResult("FAKE-SIGNATURE-BLOB", "XAdES-BES", "SHA256withRSA",
                            "FAKE-CERT-01", "CN=DEMO TICARET AS", LocalDateTime.now().minusYears(1),
                            LocalDateTime.now().plusYears(1), LocalDateTime.now(), null, null);
                }
            };
        }
    }
}
