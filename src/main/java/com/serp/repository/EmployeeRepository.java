package com.serp.repository;

import com.serp.domain.hr.Employee;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    List<Employee> findByCompanyId(Long companyId);

    Optional<Employee> findByCompanyIdAndEmployeeNo(Long companyId, String employeeNo);
}
