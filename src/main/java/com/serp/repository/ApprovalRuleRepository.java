package com.serp.repository;

import com.serp.domain.approval.ApprovalRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRuleRepository extends JpaRepository<ApprovalRule, Long> {
    List<ApprovalRule> findByCompanyIdAndDocTypeAndIsActiveTrueOrderByStepOrderAsc(Long companyId, String docType);
    List<ApprovalRule> findByCompanyIdOrderByDocTypeAscStepOrderAsc(Long companyId);
}
