package com.serp.repository;

import com.serp.domain.hr.PayrollPeriod;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollPeriodRepository extends JpaRepository<PayrollPeriod, Long> {
    List<PayrollPeriod> findByCompanyId(Long companyId);

    Optional<PayrollPeriod> findByCompanyIdAndPeriodYearAndPeriodMonth(Long companyId, Integer periodYear, Integer periodMonth);
}
