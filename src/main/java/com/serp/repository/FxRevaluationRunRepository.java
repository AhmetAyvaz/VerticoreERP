package com.serp.repository;

import com.serp.domain.accounting.FxRevaluationRun;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FxRevaluationRunRepository extends JpaRepository<FxRevaluationRun, Long> {
    List<FxRevaluationRun> findByCompanyIdOrderByValuationDateDescIdDesc(Long companyId);
}
