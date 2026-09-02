package com.serp.service.edefter;

import com.serp.config.EdefterAsyncConfig;
import com.serp.domain.edefter.EdefterEnums.EdefterJobStatus;
import com.serp.domain.edefter.EdefterJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - spec §47-48. Kuyruğa alınan e-Defter işlerini SINIRLI bir
 * thread pool'da ({@link EdefterAsyncConfig#EXECUTOR}) yürütür. Ayrı bir bean olması şpart:
 * {@code @Async} ve {@code EdefterJobService}'in {@code REQUIRES_NEW} durum-yazma metotları
 * proxy üzerinden çağrılmalı (self-invocation proxy'yi atlar).
 *
 * <p>{@code EdefterJobService} ↔ {@code EdefterJobExecutor} döngüsel bağımlılık; {@code @Lazy}
 * ile kırılır.
 */
@Component
public class EdefterJobExecutor {

    private static final Logger log = LoggerFactory.getLogger(EdefterJobExecutor.class);

    private final EdefterJobService jobService;
    private final EdefterJobRunnerRegistry runnerRegistry;

    public EdefterJobExecutor(@Lazy EdefterJobService jobService, EdefterJobRunnerRegistry runnerRegistry) {
        this.jobService = jobService;
        this.runnerRegistry = runnerRegistry;
    }

    /** enqueue afterCommit'ten çağrılır - havuzdaki bir thread'de {@link #runNow} yürütür. */
    @Async(EdefterAsyncConfig.EXECUTOR)
    public void launch(String jobId) {
        try {
            runNow(jobId);
        } catch (RuntimeException e) {
            log.error("e-Defter job yürütme çöktü: {}", jobId, e);
        }
    }

    /**
     * Bir job'u SENKRON yürütür (testler doğrudan çağırabilir). Her durum güncellemesi
     * {@code EdefterJobService}'in ayrı-transaction metotlarıyla yapılır - runner çökse bile
     * FAILED durumu + hata kalıcı olur.
     */
    public void runNow(String jobId) {
        EdefterJob job = jobService.loadByJobId(jobId);
        if (job == null) {
            log.warn("e-Defter job bulunamadı: {}", jobId);
            return;
        }
        if (!jobService.markRunning(jobId)) {
            return; // zaten çalışıyor/bitmiş - çift yürütme yok
        }

        long started = System.nanoTime();
        var params = jobService.parseParams(job.getParamsJson());
        try {
            EdefterJobRunner runner = runnerRegistry.forOperation(job.getOperation());
            if (runner == null) {
                jobService.markFinished(jobId, EdefterJobStatus.FAILED, started, "NO_RUNNER",
                        "Bu operasyon için yürütücü tanımlı değil: " + job.getOperation(), null);
                return;
            }
            String summary = runner.run(job, params);
            jobService.markFinished(jobId, EdefterJobStatus.SUCCEEDED, started, null, null, summary);
        } catch (EdefterException e) {
            jobService.markFinished(jobId, EdefterJobStatus.FAILED, started, e.getCode(), e.getMessage(), null);
        } catch (Exception e) {
            log.error("e-Defter job hatası: {} ({})", jobId, job.getOperation(), e);
            jobService.markFinished(jobId, EdefterJobStatus.FAILED, started, "INTERNAL", String.valueOf(e.getMessage()), null);
        }
    }
}
