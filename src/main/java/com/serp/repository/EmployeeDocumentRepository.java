package com.serp.repository;

import com.serp.domain.hr.EmployeeDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeDocumentRepository extends JpaRepository<EmployeeDocument, Long> {
    List<EmployeeDocument> findByEmployeeId(Long employeeId);
}
