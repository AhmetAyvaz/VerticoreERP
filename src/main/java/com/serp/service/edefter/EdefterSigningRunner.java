package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterState;
import com.serp.domain.edefter.EdefterJob;
import com.serp.domain.edefter.EdefterPeriod;
import com.serp.repository.edefter.EdefterPeriodRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 7 - EDEFTER_SIGNING job yürütücüsü. State geçişleri AYRI tx. */
@Component
public class EdefterSigningRunner implements EdefterJobRunner {

    private final EdefterSigningService signingService;
    private final EdefterPeriodRepository periodRepository;
    private final EdefterStateTransitionService stateTransitionService;

    public EdefterSigningRunner(
            EdefterSigningService signingService,
            EdefterPeriodRepository periodRepository,
            EdefterStateTransitionService stateTransitionService) {
        this.signingService = signingService;
        this.periodRepository = periodRepository;
        this.stateTransitionService = stateTransitionService;
    }

    @Override
    public EdefterJobOperation operation() {
        return EdefterJobOperation.EDEFTER_SIGNING;
    }

    @Override
    public String run(EdefterJob job, Map<String, Object> params) {
        EdefterPeriod period = periodRepository.findById(job.getPeriodId()).orElseThrow();
        if (period.getStatus() != EdefterState.SIGNING) {
            if (!List.of(EdefterState.GENERATED, EdefterState.SIGNING_FAILED, EdefterState.GIB_REJECTED)
                    .contains(period.getStatus())) {
                throw EdefterException.conflict("INVALID_STATE_FOR_SIGNING",
                        "İmzalama yalnızca GENERATED / SIGNING_FAILED / GIB_REJECTED durumundan başlatılabilir "
                                + "(mevcut: " + period.getStatus() + ").");
            }
            stateTransitionService.transition(period, EdefterState.SIGNING, job.getCreatedBy(),
                    "İmzalama başladı", job.getJobId(), job.getCorrelationId());
        }
        try {
            var r = signingService.sign(
                    job.getCompanyId(), job.getPeriodId(), job.getCreatedBy(), job.getJobId(), job.getCorrelationId());
            return "signed " + r.signedBerats() + " berat (" + r.providerType() + ")";
        } catch (RuntimeException ex) {
            EdefterPeriod p = periodRepository.findById(job.getPeriodId()).orElse(null);
            if (p != null && p.getStatus() == EdefterState.SIGNING) {
                stateTransitionService.transition(p, EdefterState.SIGNING_FAILED, job.getCreatedBy(),
                        "İmzalama başarısız: " + ex.getMessage(), job.getJobId(), job.getCorrelationId());
            }
            throw ex;
        }
    }
}
