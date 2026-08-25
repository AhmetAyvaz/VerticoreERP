package com.serp.repository;

import com.serp.domain.hr.EmployeeAddress;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeAddressRepository extends JpaRepository<EmployeeAddress, Long> {
    List<EmployeeAddress> findByCompanyIdAndEmployeeIdAndIsDeletedFalseOrderByIdAsc(Long companyId, Long employeeId);
}
