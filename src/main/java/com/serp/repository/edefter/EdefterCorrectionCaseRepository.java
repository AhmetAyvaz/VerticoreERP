package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterCorrectionCase;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1 - spec §39-40. */
public interface EdefterCorrectionCaseRepository extends JpaRepository<EdefterCorrectionCase, Long> {

    List<EdefterCorrectionCase> findByCompanyIdOrderByIdDesc(Long companyId);

    List<EdefterCorrectionCase> findByOriginalPeriodId(Long originalPeriodId);
}
