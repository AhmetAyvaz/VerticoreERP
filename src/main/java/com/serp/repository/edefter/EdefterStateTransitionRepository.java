package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterStateTransition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §7.2. */
public interface EdefterStateTransitionRepository extends JpaRepository<EdefterStateTransition, Long> {

    List<EdefterStateTransition> findByPeriodIdOrderByIdAsc(Long periodId);
}
