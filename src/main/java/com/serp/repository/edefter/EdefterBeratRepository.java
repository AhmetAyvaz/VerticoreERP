package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterBerat;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §23. */
public interface EdefterBeratRepository extends JpaRepository<EdefterBerat, Long> {

    List<EdefterBerat> findByPeriodId(Long periodId);
}
