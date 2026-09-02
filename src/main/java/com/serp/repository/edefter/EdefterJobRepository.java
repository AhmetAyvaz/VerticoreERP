package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterEnums.EdefterJobStatus;
import com.serp.domain.edefter.EdefterJob;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §47-49. */
public interface EdefterJobRepository extends JpaRepository<EdefterJob, Long> {

    Optional<EdefterJob> findByJobId(String jobId);

    Optional<EdefterJob> findByJobIdAndCompanyId(String jobId, Long companyId);

    Optional<EdefterJob> findByIdempotencyKey(String idempotencyKey);

    List<EdefterJob> findByPeriodIdAndOperationAndStatusIn(
            Long periodId, EdefterJobOperation operation, List<EdefterJobStatus> statuses);

    List<EdefterJob> findByStatusIn(List<EdefterJobStatus> statuses);

    List<EdefterJob> findByCompanyIdAndPeriodIdOrderByIdDesc(Long companyId, Long periodId);
}
