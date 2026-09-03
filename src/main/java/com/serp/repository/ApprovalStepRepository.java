package com.serp.repository;

import com.serp.domain.approval.ApprovalStep;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalStepRepository extends JpaRepository<ApprovalStep, Long> {
    List<ApprovalStep> findByCompanyIdAndDocTypeAndDocIdOrderByStepOrderAsc(Long companyId, String docType, Long docId);
    List<ApprovalStep> findByCompanyIdAndStatusOrderByCreatedAtAsc(Long companyId, String status);
    void deleteByCompanyIdAndDocTypeAndDocId(Long companyId, String docType, Long docId);
}
