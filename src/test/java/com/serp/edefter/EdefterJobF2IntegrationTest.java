package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterJobStatus;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.FiscalYearRepository;
import com.serp.repository.edefter.EdefterJobRepository;
import com.serp.repository.edefter.EdefterPeriodRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterJobExecutor;
import com.serp.service.edefter.EdefterJobRunner;
import com.serp.service.edefter.EdefterJobService;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - async job altyapısı (spec §47-49, §72-73).
 *
 * <p>KAPSAM: enqueue → QUEUED + correlation; (period, operation) başına tek aktif job (spec §49
 * - ikinci enqueue AYNI job'u döner); runner yoksa NO_RUNNER FAILED; başarılı runner →
 * SUCCEEDED + süre + özet; runner {@code EdefterException} → o hata koduyla FAILED; çift
 * runNow → no-op (çift yürütme yok); cancel yalnızca QUEUED; takılı RUNNING job süpürülür.
 */
@SpringBootTest
@Transactional
class EdefterJobF2IntegrationTest {

    private static final Long COMPANY = 1L;

    @Autowired EdefterJobService jobService;
    @Autowired EdefterJobExecutor executor;
    @Autowired EdefterJobRepository jobRepository;
    @Autowired EdefterPeriodRepository periodRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void reset() {
        ControllableRunner.behavior = job -> "ok";
    }

    private Long newPeriodId() {
        // Kendi izole mali yılını oluşturur - paylaşımlı dev DB'de "en yeni mali yıl"
        // global durumuna bağımlı kalmaz (bkz. F3-F9 aynı desen).
        int y = 5000 + (int) (seq % 900);
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(COMPANY);
        fy.setStartDate(java.time.LocalDate.of(y, 1, 1));
        fy.setEndDate(java.time.LocalDate.of(y, 12, 31));
        fy.setStatus(com.serp.domain.company.FiscalYearStatus.OPEN);
        fy.setYear(y);
        fy.setCreatedAt(LocalDateTime.now());
        fy = fiscalYearRepository.saveAndFlush(fy);
        EdefterPeriod p = new EdefterPeriod();
        p.setCompanyId(COMPANY);
        p.setFiscalYearId(fy.getId());
        p.setPeriodYear(y);
        p.setPeriodMonth((int) (seq++ % 12) + 1);
        p.setStartDate(java.time.LocalDate.of(y, p.getPeriodMonth(), 1));
        p.setEndDate(p.getStartDate().withDayOfMonth(p.getStartDate().lengthOfMonth()));
        p.setStatus(EdefterState.DRAFT);
        return periodRepository.saveAndFlush(p).getId();
    }

    // ═══════════════════════════════════════════════════════════════════════

    @Test
    void enqueue_createsQueuedJob_withCorrelationId() {
        long pid = newPeriodId();
        EdefterJob job = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_PRECHECK, pid, Map.of("a", 1));

        assertThat(job.getJobId()).isNotBlank();
        assertThat(job.getCorrelationId()).isNotBlank();
        assertThat(job.getStatus()).isEqualTo(EdefterJobStatus.QUEUED);
        assertThat(job.getIdempotencyKey()).startsWith("EDEFTER_PRECHECK:" + pid + ":");
        assertThat(job.getParamsJson()).contains("\"a\"");
    }

    @Test
    void secondEnqueue_whileActive_returnsSameJob_notNew() {
        long pid = newPeriodId();
        long before = jobRepository.count();

        EdefterJob first = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_GENERATION, pid, Map.of());
        EdefterJob second = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_GENERATION, pid, Map.of("x", 9));

        assertThat(second.getJobId()).isEqualTo(first.getJobId()); // spec §49 - idempotent
        assertThat(jobRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void runNow_noRunnerForOperation_failsWithNoRunner() {
        // EDEFTER_DOWNLOAD senkron bir işlemdir - hiçbir zaman bir EdefterJobRunner'ı yoktur.
        EdefterJob job = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_DOWNLOAD, newPeriodId(), Map.of());
        executor.runNow(job.getJobId());

        EdefterJob done = jobRepository.findByJobId(job.getJobId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(EdefterJobStatus.FAILED);
        assertThat(done.getErrorCode()).isEqualTo("NO_RUNNER");
        assertThat(done.getFinishedAt()).isNotNull();
    }

    @Test
    void runNow_runnerSucceeds_jobSucceededWithDurationAndSummary() {
        ControllableRunner.behavior = job -> "42 kayıt işlendi";
        EdefterJob job = jobService.enqueue(COMPANY, 1L, ControllableRunner.OP, newPeriodId(), Map.of());
        executor.runNow(job.getJobId());

        EdefterJob done = jobRepository.findByJobId(job.getJobId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(EdefterJobStatus.SUCCEEDED);
        assertThat(done.getDurationMs()).isNotNull();
        assertThat(done.getProgressJson()).contains("42 kayıt işlendi");
        assertThat(done.getErrorCode()).isNull();
    }

    @Test
    void runNow_runnerThrowsEdefterException_failsWithThatCode() {
        ControllableRunner.behavior = job -> {
            throw EdefterException.conflict("JOURNAL_UNBALANCED", "3 fiş dengesiz");
        };
        EdefterJob job = jobService.enqueue(COMPANY, 1L, ControllableRunner.OP, newPeriodId(), Map.of());
        executor.runNow(job.getJobId());

        EdefterJob done = jobRepository.findByJobId(job.getJobId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(EdefterJobStatus.FAILED);
        assertThat(done.getErrorCode()).isEqualTo("JOURNAL_UNBALANCED");
        assertThat(done.getErrorMessage()).contains("dengesiz");
    }

    @Test
    void runNow_calledTwice_secondIsNoOp_noDoubleExecution() {
        java.util.concurrent.atomic.AtomicInteger runs = new java.util.concurrent.atomic.AtomicInteger();
        ControllableRunner.behavior = job -> "run #" + runs.incrementAndGet();
        EdefterJob job = jobService.enqueue(COMPANY, 1L, ControllableRunner.OP, newPeriodId(), Map.of());

        executor.runNow(job.getJobId());
        executor.runNow(job.getJobId()); // job artık SUCCEEDED - markRunning false döner

        assertThat(runs.get()).isEqualTo(1);
    }

    @Test
    void cancel_queuedJob_becomesCancelled_butRunningOrTerminalRejected() {
        EdefterJob queued = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_DOWNLOAD, newPeriodId(), Map.of());
        EdefterJob cancelled = jobService.cancel(queued.getJobId(), COMPANY, 1L);
        assertThat(cancelled.getStatus()).isEqualTo(EdefterJobStatus.CANCELLED);

        // terminal job tekrar iptal edilemez
        assertThatThrownBy(() -> jobService.cancel(queued.getJobId(), COMPANY, 1L))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("JOB_NOT_CANCELLABLE"));
    }

    @Test
    void sweepStuckJobs_marksOldRunningJobsFailed() {
        EdefterJob job = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_SUBMISSION, newPeriodId(), Map.of());
        // elle RUNNING + eski startedAt (executor thread'i çökmüş gibi)
        EdefterJob e = jobRepository.findByJobId(job.getJobId()).orElseThrow();
        e.setStatus(EdefterJobStatus.RUNNING);
        e.setStartedAt(LocalDateTime.now().minusHours(2));
        jobRepository.saveAndFlush(e);

        int swept = jobService.sweepStuckJobs(LocalDateTime.now().minusMinutes(30));
        assertThat(swept).isGreaterThanOrEqualTo(1);

        EdefterJob after = jobRepository.findByJobId(job.getJobId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(EdefterJobStatus.FAILED);
        assertThat(after.getErrorCode()).isEqualTo("STUCK");
    }

    @Test
    void idempotencyKey_deterministic_sameParamsSameBase() {
        long pid = newPeriodId();
        EdefterJob a = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_GIB_STATUS_CHECK, pid,
                Map.of("k1", "v1", "k2", 2));
        executor.runNow(a.getJobId()); // terminal yap
        EdefterJob b = jobService.enqueue(COMPANY, 1L, EdefterJobOperation.EDEFTER_GIB_STATUS_CHECK, pid,
                Map.of("k2", 2, "k1", "v1")); // farklı sıra, aynı içerik

        String baseA = a.getIdempotencyKey();
        String baseB = b.getIdempotencyKey().contains(":r") ? b.getIdempotencyKey().substring(0, b.getIdempotencyKey().indexOf(":r")) : b.getIdempotencyKey();
        assertThat(baseB).isEqualTo(baseA); // anahtar sırasından bağımsız
    }

    // ── controllable test runner ─────────────────────────────────────────────

    static class ControllableRunner implements EdefterJobRunner {
        // Bu operasyon üretimde {@code EdefterIntegrityScanRunner}'a aittir; test bağlamı o bean'i
        // {@link Cfg#excludeRealIntegrityScanRunner()} ile kaldırır, böylece kontrol edilebilir
        // runner tek sahiptir (registry aynı operasyon için iki runner'ı reddeder).
        static final EdefterJobOperation OP = EdefterJobOperation.EDEFTER_INTEGRITY_SCAN;
        static volatile Function<EdefterJob, String> behavior = job -> "ok";

        @Override
        public EdefterJobOperation operation() {
            return OP;
        }

        @Override
        public String run(EdefterJob job, Map<String, Object> params) {
            return behavior.apply(job);
        }
    }

    @TestConfiguration
    static class Cfg {
        @Bean
        ControllableRunner controllableRunner() {
            return new ControllableRunner();
        }

        /** Üretimdeki {@code EdefterIntegrityScanRunner} bean'ini bağlamdan çıkarır; aksi halde
         * {@link ControllableRunner} ile aynı operasyonu paylaşıp registry'yi patlatır. */
        @Bean
        static BeanFactoryPostProcessor excludeRealIntegrityScanRunner() {
            return bf -> {
                if (bf instanceof BeanDefinitionRegistry reg
                        && reg.containsBeanDefinition("edefterIntegrityScanRunner")) {
                    reg.removeBeanDefinition("edefterIntegrityScanRunner");
                }
            };
        }
    }
}
