package com.serp.repository;

import com.serp.domain.finance.InternalTransfer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InternalTransferRepository extends JpaRepository<InternalTransfer, Long> {
    long countByCompanyId(Long companyId);
}
