package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterPrecheckResult;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §10-12. */
public interface EdefterPrecheckResultRepository extends JpaRepository<EdefterPrecheckResult, Long> {

    List<EdefterPrecheckResult> findByRunIdOrderByIdAsc(Long runId);

    List<EdefterPrecheckResult> findByPeriodIdOrderByIdDesc(Long periodId);
}
