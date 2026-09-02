package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterJob;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 5 - EDEFTER_NUMBERING job yürütücüsü. */
@Component
public class EdefterNumberingRunner implements EdefterJobRunner {

    private final EdefterNumberingEngine numberingEngine;

    public EdefterNumberingRunner(EdefterNumberingEngine numberingEngine) {
        this.numberingEngine = numberingEngine;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_NUMBERING;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        var r = numberingEngine.numberAndLock(
                job.getCompanyId(), job.getPeriodId(), job.getCreatedBy(), job.getJobId(), job.getCorrelationId());
        return "numbered " + r.startNumber() + ".." + r.endNumber()
                + " (" + r.entryCount() + " fiş / " + r.lineCount() + " satır) - dönem LOCKED";
    }
}
