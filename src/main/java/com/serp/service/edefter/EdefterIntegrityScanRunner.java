package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterJob;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 9 - EDEFTER_INTEGRITY_SCAN job yürütücüsü (manuel tetik;
 * gecelik tarama {@link EdefterArchiveIntegrityJob}'da). */
@Component
public class EdefterIntegrityScanRunner implements EdefterJobRunner {

    private final EdefterArchiveService archiveService;

    public EdefterIntegrityScanRunner(EdefterArchiveService archiveService) {
        this.archiveService = archiveService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_INTEGRITY_SCAN;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        var r = archiveService.verifyIntegrity(job.getCompanyId(), job.getPeriodId());
        return "checked=" + r.checked() + " ok=" + r.ok() + " mismatch=" + r.mismatch() + " missing=" + r.missing();
    }
}
