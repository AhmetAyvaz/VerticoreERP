package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterPeriodRepository;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 4 - EDEFTER_PRECHECK job yürütücüsü. {@link
 * EdefterPreflightAuditEngine}'i çalıştırır, sonuca göre dönemi PRECHECK_PASSED / PRECHECK_FAILED
 * durumuna taşır (tek geçiş kapısı: {@link EdefterStateTransitionService}).
 */
@Component
public class EdefterPreflightRunner implements EdefterJobRunner {

    private final EdefterPreflightAuditEngine engine;
    private final EdefterPeriodRepository periodRepository;
    private final EdefterStateTransitionService stateTransitionService;

    public EdefterPreflightRunner(
            EdefterPreflightAuditEngine engine,
            EdefterPeriodRepository periodRepository,
            EdefterStateTransitionService stateTransitionService) {
        this.engine = engine;
        this.periodRepository = periodRepository;
        this.stateTransitionService = stateTransitionService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_PRECHECK;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        var summary = engine.run(job.getCompanyId(), job.getPeriodId(), job.getId());

        EdefterPeriod period = periodRepository.findById(job.getPeriodId()).orElseThrow();
        if (period.getStatus() == EdefterState.PRECHECK_RUNNING) {
            EdefterState target = summary.passed() ? EdefterState.PRECHECK_PASSED : EdefterState.PRECHECK_FAILED;
            stateTransitionService.transition(period, target, job.getCreatedBy(),
                    "Ön kontrol: " + summary.errors() + " hata / " + summary.warnings() + " uyarı",
                    job.getJobId(), job.getCorrelationId());
        }
        return "passed=" + summary.passed() + " errors=" + summary.errors()
                + " warnings=" + summary.warnings() + " infos=" + summary.infos();
    }
}
