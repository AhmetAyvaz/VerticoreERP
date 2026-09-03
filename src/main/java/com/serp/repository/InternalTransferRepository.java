package com.serp.repository;

import com.serp.domain.finance.InternalTransfer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InternalTransferRepository extends JpaRepository<InternalTransfer, Long> {

    java.util.List<com.serp.domain.finance.InternalTransfer> findByCompanyIdOrderByIdDesc(Long companyId);

    long countByCompanyId(Long companyId);

    /** bkz. AUDIT_REPORT.md v5 bulgu 1.2 - Kasa/Banka hesap silme guard'ı için. */
    boolean existsBySourceAccountIdOrTargetAccountId(Long sourceAccountId, Long targetAccountId);
}
