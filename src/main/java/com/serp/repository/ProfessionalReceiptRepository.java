package com.serp.repository;

import com.serp.domain.finance.ProfessionalReceipt;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProfessionalReceiptRepository extends JpaRepository<ProfessionalReceipt, Long> {
    List<ProfessionalReceipt> findByCompanyIdOrderByReceiptDateDescIdDesc(Long companyId);
    boolean existsByCompanyIdAndReceiptTypeAndReceiptNumber(Long companyId, String receiptType, String receiptNumber);
}
