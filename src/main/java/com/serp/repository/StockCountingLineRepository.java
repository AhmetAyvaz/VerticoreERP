package com.serp.repository;

import com.serp.domain.inventory.StockCountingLine;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockCountingLineRepository extends JpaRepository<StockCountingLine, Long> {

    List<StockCountingLine> findByStockCountingIdOrderByUpdatedAtDesc(Long stockCountingId);

    Optional<StockCountingLine> findByStockCountingIdAndProductId(Long stockCountingId, Long productId);

    void deleteByStockCountingId(Long stockCountingId);
}
