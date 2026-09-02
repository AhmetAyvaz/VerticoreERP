package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterGenerationRun;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §69-71. */
public interface EdefterGenerationRunRepository extends JpaRepository<EdefterGenerationRun, Long> {

    List<EdefterGenerationRun> findByPeriodIdOrderByIdDesc(Long periodId);
}
