package com.serp.repository;

import com.serp.domain.hr.SeveranceCalculation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeveranceCalculationRepository extends JpaRepository<SeveranceCalculation, Long> {
    List<SeveranceCalculation> findByCompanyIdOrderByCalcDateDesc(Long companyId);

    List<SeveranceCalculation> findByCompanyIdAndEmployeeIdOrderByCalcDateDesc(Long companyId, Long employeeId);
}
