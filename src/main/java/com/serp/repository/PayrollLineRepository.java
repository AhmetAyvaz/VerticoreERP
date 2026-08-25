package com.serp.repository;

import com.serp.domain.hr.PayrollLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollLineRepository extends JpaRepository<PayrollLine, Long> {
    List<PayrollLine> findByPayrollPeriodId(Long payrollPeriodId);

    void deleteByPayrollPeriodId(Long payrollPeriodId);
}
