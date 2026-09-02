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
import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.domain.edefter.EdefterEnums.SubmissionErrorClass;
import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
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
import com.serp.repository.edefter.EdefterSubmissionRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterGenerationService;
import com.serp.service.edefter.EdefterGibStatusService;
import com.serp.service.edefter.EdefterNumberingEngine;
import com.serp.service.edefter.EdefterPeriodService;
import com.serp.service.edefter.EdefterSubmissionProvider;
import com.serp.service.edefter.EdefterSubmissionRunner;
import com.serp.service.edefter.EdefterSubmissionService;
import com.serp.service.edefter.EdefterSigningRunner;
import com.serp.service.edefter.EdefterStateTransitionService;
import com.serp.service.edefter.SignerProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - GİB gönderim motoru (spec §30-35).
 *
 * <p>KAPSAM: NOT_CONFIGURED → geri SIGNED; MOCK → SUBMITTED + submission + berat SUBMITTED;
 * idempotency (aynı berat seti tekrar → ALREADY_SUBMITTED); transient hata → SIGNED + submission
 * FAILED/TRANSIENT + retry sayacı; permanent red → GIB_REJECTED; durum sorgusu MOCK → GIB_APPROVED
 * + berat GIB_APPROVED + hash.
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
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void reset() {
        FakeSubmissionProvider.behavior = req -> EdefterSubmissionProvider.SubmitResult.ok("REF", "SUB", "ok");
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

    /** enable → precheck-pass → number → generate → sign (FakeSigner) → SIGNED dönem. */
    private EdefterPeriod signedPeriod(int year) {
        setParam("EDEFTER_SIGN_PROVIDER", "LOCAL_MALI_MUHUR");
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

    @Test
    void submit_notConfigured_returnsToSigned() {
        setParam("EDEFTER_SUBMIT_PROVIDER", "NOT_CONFIGURED");
        EdefterPeriod p = signedPeriod(2090);
        assertThat(p.getStatus()).isEqualTo(EdefterState.SIGNED);

        assertThatThrownBy(() -> submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of()))
                .isInstanceOf(EdefterException.class);
        assertThat(periodRepository.findById(p.getId()).orElseThrow().getStatus()).isEqualTo(EdefterState.SIGNED);
    }

    @Test
    void submit_mockProvider_reachesSubmitted_withSubmissionRow() {
        setParam("EDEFTER_SUBMIT_PROVIDER", "MOCK");
        EdefterPeriod p = signedPeriod(2091);

        String summary = submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        assertThat(summary).contains("outcome=SUBMITTED");

        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(re.getStatus()).isEqualTo(EdefterState.SUBMITTED);
        assertThat(re.getSubmissionId()).isNotNull();
        var sub = submissionRepository.findById(re.getSubmissionId()).orElseThrow();
        assertThat(sub.getStatus()).isEqualTo(EdefterSubmissionStatus.SUBMITTED);
        assertThat(sub.getGibReference()).startsWith("MOCK-");
        assertThat(sub.getProvider()).isEqualTo(SubmissionProviderType.MOCK);
        assertThat(beratRepository.findByPeriodId(p.getId())).allSatisfy(b ->
                assertThat(b.getStatus()).isEqualTo(EdefterBeratStatus.SUBMITTED));
    }

    @Test
    void submit_idempotent_secondCallReturnsAlreadySubmitted() {
        setParam("EDEFTER_SUBMIT_PROVIDER", "MOCK");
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
    void submit_transientFailure_returnsToSigned_recordsRetryAndClass() {
        setParam("EDEFTER_SUBMIT_PROVIDER", "SANDBOX");
        FakeSubmissionProvider.behavior = req ->
                EdefterSubmissionProvider.SubmitResult.transientFailure("TIMEOUT", "geçici zaman aşımı");
        EdefterPeriod p = signedPeriod(2093);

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
    void submit_permanentReject_reachesGibRejected() {
        setParam("EDEFTER_SUBMIT_PROVIDER", "SANDBOX");
        FakeSubmissionProvider.behavior = req ->
                EdefterSubmissionProvider.SubmitResult.permanentReject("SCHEMA_INVALID", "berat şeması geçersiz");
        EdefterPeriod p = signedPeriod(2094);

        String summary = submissionRunner.run(job(p.getId(), EdefterJobOperation.EDEFTER_SUBMISSION), Map.of());
        assertThat(summary).contains("outcome=GIB_REJECTED");
        EdefterPeriod re = periodRepository.findById(p.getId()).orElseThrow();
        assertThat(re.getStatus()).isEqualTo(EdefterState.GIB_REJECTED);
        var sub = submissionRepository.findById(re.getSubmissionId()).orElseThrow();
        assertThat(sub.getStatus()).isEqualTo(EdefterSubmissionStatus.GIB_REJECTED);
        assertThat(sub.getLastErrorClass()).isEqualTo(SubmissionErrorClass.PERMANENT);
    }

    @Test
    void gibStatusCheck_mockApproved_movesToGibApproved_withApprovedBeratHash() {
        setParam("EDEFTER_SUBMIT_PROVIDER", "MOCK");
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

    // ── test sağlayıcıları ───────────────────────────────────────────────────

    static class FakeSubmissionProvider implements EdefterSubmissionProvider {
        static volatile Function<SubmitRequest, SubmitResult> behavior =
                req -> SubmitResult.ok("REF", "SUB", "ok");

        @Override public SubmissionProviderType type() {
            return SubmissionProviderType.SANDBOX;
        }
        @Override public boolean isConfigured(Long companyId) {
            return true;
        }
        @Override public SubmitResult submit(SubmitRequest request) {
            return behavior.apply(request);
        }
        @Override public StatusResult checkStatus(StatusRequest request) {
            return new StatusResult("APPROVED", "REF", Map.of(), "fake approved");
        }
    }

    @TestConfiguration
    static class Cfg {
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
                    return new SignResult("SIG", "XAdES-BES", "SHA256withRSA", "CERT-1", "CN=DEMO",
                            LocalDateTime.now().minusYears(1), LocalDateTime.now().plusYears(1),
                            LocalDateTime.now(), null, null);
                }
            };
        }

        @Bean
        EdefterSubmissionProvider fakeSubmissionProvider() {
            return new FakeSubmissionProvider();
        }
    }
}
