package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterPeriodRepository;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 9 - EDEFTER_ARCHIVE job yürütücüsü. */
@Component
public class EdefterArchiveRunner implements EdefterJobRunner {

    private final EdefterArchiveService archiveService;
    private final EdefterPeriodRepository periodRepository;
    private final EdefterStateTransitionService stateTransitionService;

    public EdefterArchiveRunner(
            EdefterArchiveService archiveService,
            EdefterPeriodRepository periodRepository,
            EdefterStateTransitionService stateTransitionService) {
        this.archiveService = archiveService;
        this.periodRepository = periodRepository;
        this.stateTransitionService = stateTransitionService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_ARCHIVE;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        try {
            var r = archiveService.archive(
                    job.getCompanyId(), job.getPeriodId(), job.getCreatedBy(), job.getJobId(), job.getCorrelationId());
            return "primary=" + r.primaryCopies() + " secondary=" + r.secondaryCopies();
        } catch (RuntimeException ex) {
            EdefterPeriod p = periodRepository.findById(job.getPeriodId()).orElse(null);
            if (p != null && p.getStatus() == EdefterState.ARCHIVING) {
                stateTransitionService.transition(p, EdefterState.ARCHIVE_FAILED, job.getCreatedBy(),
                        "Arşivleme başarısız: " + ex.getMessage(), job.getJobId(), job.getCorrelationId());
            }
            throw ex;
        }
    }
}
