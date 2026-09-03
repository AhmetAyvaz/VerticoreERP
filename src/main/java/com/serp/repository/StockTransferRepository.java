package com.serp.repository;

import com.serp.domain.inventory.StockTransfer;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockTransferRepository extends JpaRepository<StockTransfer, Long> {
    java.util.List<com.serp.domain.inventory.StockTransfer> findByCompanyIdAndIsDeletedFalseOrderByIdDesc(Long companyId);

    java.util.List<com.serp.domain.inventory.StockTransfer> findByCompanyIdOrderByIdDesc(Long companyId);

    long countByCompanyId(Long companyId);
}
