package com.serp.repository;

import com.serp.domain.hr.EmployeeGarnishment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeGarnishmentRepository extends JpaRepository<EmployeeGarnishment, Long> {
    List<EmployeeGarnishment> findByCompanyIdAndEmployeeIdOrderByPriorityAscIdAsc(Long companyId, Long employeeId);
    List<EmployeeGarnishment> findByCompanyIdAndEmployeeIdAndStatusOrderByPriorityAscIdAsc(Long companyId, Long employeeId, String status);
    List<EmployeeGarnishment> findByCompanyIdOrderByEmployeeIdAscPriorityAsc(Long companyId);
}
