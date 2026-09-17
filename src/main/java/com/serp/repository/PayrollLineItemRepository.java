package com.serp.repository;

import com.serp.domain.hr.PayrollLineItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollLineItemRepository extends JpaRepository<PayrollLineItem, Long> {
    List<PayrollLineItem> findByPayrollLineId(Long payrollLineId);

    List<PayrollLineItem> findByPayrollLineIdIn(List<Long> payrollLineIds);

    Optional<PayrollLineItem> findByIdAndPayrollLineId(Long id, Long payrollLineId);

    void deleteByPayrollLineId(Long payrollLineId);
}
