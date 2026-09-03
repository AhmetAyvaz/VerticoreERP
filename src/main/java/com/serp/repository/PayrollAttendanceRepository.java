package com.serp.repository;

import com.serp.domain.hr.PayrollAttendance;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollAttendanceRepository extends JpaRepository<PayrollAttendance, Long> {
    List<PayrollAttendance> findByCompanyIdAndPayrollPeriodId(Long companyId, Long payrollPeriodId);

    List<PayrollAttendance> findByCompanyIdAndPayrollPeriodIdAndEmployeeId(Long companyId, Long payrollPeriodId, Long employeeId);

    void deleteByCompanyIdAndPayrollPeriodIdAndEmployeeId(Long companyId, Long payrollPeriodId, Long employeeId);
}
