package com.serp.repository;

import com.serp.domain.workflow.WorkflowDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowDefinitionRepository extends JpaRepository<WorkflowDefinition, String> {
}
