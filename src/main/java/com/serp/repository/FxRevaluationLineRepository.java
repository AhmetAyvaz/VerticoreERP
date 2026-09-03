package com.serp.repository;

import com.serp.domain.accounting.FxRevaluationLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FxRevaluationLineRepository extends JpaRepository<FxRevaluationLine, Long> {
    List<FxRevaluationLine> findByRunId(Long runId);
    void deleteByRunId(Long runId);
}
