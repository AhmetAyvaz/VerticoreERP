package com.serp.repository;

import com.serp.domain.inventory.StockTransfer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockTransferRepository extends JpaRepository<StockTransfer, Long> {
    long countByCompanyId(Long companyId);
}
