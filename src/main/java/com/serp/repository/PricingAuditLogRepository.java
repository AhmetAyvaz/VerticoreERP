package com.serp.repository;

import com.serp.domain.pricing.PricingAuditLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** bkz. PROGRESS madde 126 FAZ 1 / §7. */
public interface PricingAuditLogRepository extends JpaRepository<PricingAuditLog, Long> {

    List<PricingAuditLog> findByCompanyIdAndDocumentTypeAndDocumentIdOrderByIdDesc(
            Long companyId, String documentType, Long documentId);

    List<PricingAuditLog> findByCompanyIdOrderByIdDesc(Long companyId);
}
