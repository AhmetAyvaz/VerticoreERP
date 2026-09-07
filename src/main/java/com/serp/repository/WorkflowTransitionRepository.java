package com.serp.repository;

import com.serp.domain.workflow.WorkflowTransition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowTransitionRepository extends JpaRepository<WorkflowTransition, Long> {

    List<WorkflowTransition> findByActiveTrue();

    List<WorkflowTransition> findByDocumentTypeOrderByFromStateAscToStateAsc(String documentType);
}
