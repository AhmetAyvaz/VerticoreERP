package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterSubmission;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §30-33. */
public interface EdefterSubmissionRepository extends JpaRepository<EdefterSubmission, Long> {

    Optional<EdefterSubmission> findByIdempotencyKey(String idempotencyKey);

    List<EdefterSubmission> findByPeriodIdOrderByIdDesc(Long periodId);
}
