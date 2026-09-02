package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterJob;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 8 - EDEFTER_GIB_STATUS_CHECK job yürütücüsü. */
@Component
public class EdefterGibStatusRunner implements EdefterJobRunner {

    private final EdefterGibStatusService gibStatusService;

    public EdefterGibStatusRunner(EdefterGibStatusService gibStatusService) {
        this.gibStatusService = gibStatusService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_GIB_STATUS_CHECK;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        var r = gibStatusService.check(
                job.getCompanyId(), job.getPeriodId(), job.getCreatedBy(), job.getJobId(), job.getCorrelationId());
        return "state=" + r.state() + " approved=" + r.approved();
    }
}
