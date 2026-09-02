package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterPeriodRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - EDEFTER_GENERATION job yürütücüsü.
 *
 * <p>State geçişleri AYRI transaction'larda (bu runner'da) yapılır: kaynak durum → GENERATING
 * (commit) → {@link EdefterGenerationService#generate} (kendi tx'i; başarısızsa rollback ama
 * GENERATING durumu kalır) → başarı: generate içinde GENERATED; başarısızlık: bu runner
 * GENERATION_FAILED'a taşır.
 */
@Component
public class EdefterGenerationRunner implements EdefterJobRunner {

    private final EdefterGenerationService generationService;
    private final EdefterPeriodRepository periodRepository;
    private final EdefterStateTransitionService stateTransitionService;

    public EdefterGenerationRunner(
            EdefterGenerationService generationService,
            EdefterPeriodRepository periodRepository,
            EdefterStateTransitionService stateTransitionService) {
        this.generationService = generationService;
        this.periodRepository = periodRepository;
        this.stateTransitionService = stateTransitionService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_GENERATION;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        toGenerating(job);
        try {
            var r = generationService.generate(
                    job.getCompanyId(), job.getPeriodId(), job.getCreatedBy(), job.getJobId(), job.getCorrelationId());
            return "run=" + r.runId() + " journalParts=" + r.journalParts()
                    + " artifacts=" + r.totalArtifacts() + " berats=" + r.berats()
                    + " contentHash=" + r.journalContentHash();
        } catch (RuntimeException ex) {
            toFailed(job, ex);
            throw ex;
        }
    }

    public void toGenerating(EdefterJob job) {
        EdefterPeriod period = periodRepository.findById(job.getPeriodId()).orElseThrow();
        if (period.getStatus() == EdefterState.GENERATING) {
            return;
        }
        if (!List.of(EdefterState.LOCKED, EdefterState.GENERATION_FAILED, EdefterState.GENERATED, EdefterState.GIB_REJECTED)
                .contains(period.getStatus())) {
            throw EdefterException.conflict("INVALID_STATE_FOR_GENERATION",
                    "XML üretimi yalnızca LOCKED / GENERATION_FAILED / GENERATED / GIB_REJECTED durumundan başlatılabilir "
                            + "(mevcut: " + period.getStatus() + ").");
        }
        stateTransitionService.transition(period, EdefterState.GENERATING, job.getCreatedBy(),
                "XML üretimi başladı", job.getJobId(), job.getCorrelationId());
    }

    public void toFailed(EdefterJob job, RuntimeException ex) {
        EdefterPeriod period = periodRepository.findById(job.getPeriodId()).orElse(null);
        if (period != null && period.getStatus() == EdefterState.GENERATING) {
            stateTransitionService.transition(period, EdefterState.GENERATION_FAILED, job.getCreatedBy(),
                    "XML üretimi başarısız: " + ex.getMessage(), job.getJobId(), job.getCorrelationId());
        }
    }
}
