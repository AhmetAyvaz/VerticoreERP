package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterPeriodRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 8 - EDEFTER_SUBMISSION job yürütücüsü. */
@Component
public class EdefterSubmissionRunner implements EdefterJobRunner {

    private final EdefterSubmissionService submissionService;
    private final EdefterPeriodRepository periodRepository;
    private final EdefterStateTransitionService stateTransitionService;

    public EdefterSubmissionRunner(
            EdefterSubmissionService submissionService,
            EdefterPeriodRepository periodRepository,
            EdefterStateTransitionService stateTransitionService) {
        this.submissionService = submissionService;
        this.periodRepository = periodRepository;
        this.stateTransitionService = stateTransitionService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_SUBMISSION;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        EdefterPeriod period = periodRepository.findById(job.getPeriodId()).orElseThrow();
        if (period.getStatus() != EdefterState.SUBMITTING) {
            if (!List.of(EdefterState.SIGNED, EdefterState.GIB_REJECTED).contains(period.getStatus())) {
                throw EdefterException.conflict("INVALID_STATE_FOR_SUBMISSION",
                        "Gönderim yalnızca SIGNED / GIB_REJECTED durumundan başlatılabilir (mevcut: " + period.getStatus() + ").");
            }
            stateTransitionService.transition(period, EdefterState.SUBMITTING, job.getCreatedBy(),
                    "GİB gönderimi başladı", job.getJobId(), job.getCorrelationId());
        }
        try {
            var r = submissionService.submit(
                    job.getCompanyId(), job.getPeriodId(), job.getCreatedBy(), job.getJobId(), job.getCorrelationId());
            if (r.outcome() == EdefterSubmissionService.Outcome.TRANSIENT_FAILURE) {
                // dönem SIGNED'a geri döndü, submission kaydı FAILED olarak KALICI - iş yeniden denenebilir.
                throw EdefterException.conflict("SUBMISSION_TRANSIENT_FAILURE", r.message());
            }
            return "outcome=" + r.outcome() + " submissionId=" + r.submissionId()
                    + (r.gibReference() != null ? " ref=" + r.gibReference() : "");
        } catch (EdefterException ex) {
            if (!"SUBMISSION_TRANSIENT_FAILURE".equals(ex.getCode())) {
                // NOT_CONFIGURED vb. - SUBMITTING'de kaldıysa SIGNED'a geri al.
                EdefterPeriod p = periodRepository.findById(job.getPeriodId()).orElse(null);
                if (p != null && p.getStatus() == EdefterState.SUBMITTING) {
                    stateTransitionService.transition(p, EdefterState.SIGNED, job.getCreatedBy(),
                            "Gönderim başlatılamadı: " + ex.getMessage(), job.getJobId(), job.getCorrelationId());
                }
            }
            throw ex;
        }
    }
}
