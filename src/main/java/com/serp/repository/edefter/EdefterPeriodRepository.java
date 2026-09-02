package com.serp.repository.edefter;

import com.serp.domain.edefter.EdefterPeriod;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 127 FAZ 1. */
public interface EdefterPeriodRepository extends JpaRepository<EdefterPeriod, Long> {

    List<EdefterPeriod> findByCompanyIdAndFiscalYearIdOrderByPeriodMonthAsc(Long companyId, Long fiscalYearId);

    List<EdefterPeriod> findByCompanyIdOrderByPeriodYearDescPeriodMonthDesc(Long companyId);

    Optional<EdefterPeriod> findByIdAndCompanyId(Long id, Long companyId);

    Optional<EdefterPeriod> findByCompanyIdAndFiscalYearIdAndPeriodYearAndPeriodMonth(
            Long companyId, Long fiscalYearId, Integer periodYear, Integer periodMonth);

    boolean existsByCompanyIdAndFiscalYearId(Long companyId, Long fiscalYearId);
}
