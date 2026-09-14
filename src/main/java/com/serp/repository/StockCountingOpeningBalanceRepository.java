package com.serp.repository;

import com.serp.domain.inventory.StockCountingOpeningBalance;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockCountingOpeningBalanceRepository extends JpaRepository<StockCountingOpeningBalance, Long> {
    List<StockCountingOpeningBalance> findByStockCountingId(Long stockCountingId);
}
