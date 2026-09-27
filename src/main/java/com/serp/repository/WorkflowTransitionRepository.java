package com.serp.repository;

import com.serp.domain.workflow.WorkflowTransition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowTransitionRepository extends JpaRepository<WorkflowTransition, Long> {

    /** bkz. WorkflowEngine#build - tüm şirketlerin grafiği tek seferde belleğe alınır. */
    List<WorkflowTransition> findByActiveTrue();

    List<WorkflowTransition> findByCompanyIdAndDocumentTypeOrderByFromStateAscToStateAsc(Long companyId, String documentType);

    /** bkz. CompanyProvisioningService#cloneWorkflowTransitions - Şablon Şirket klonlaması. */
    List<WorkflowTransition> findByCompanyId(Long companyId);
}
