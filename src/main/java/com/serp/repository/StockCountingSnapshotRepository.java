package com.serp.repository;

import com.serp.domain.inventory.StockCountingSnapshot;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockCountingSnapshotRepository extends JpaRepository<StockCountingSnapshot, Long> {
    List<StockCountingSnapshot> findByStockCountingId(Long stockCountingId);
}
