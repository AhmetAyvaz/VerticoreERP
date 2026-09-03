package com.serp.repository;

import com.serp.domain.inventory.StockScrapItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockScrapItemRepository extends JpaRepository<StockScrapItem, Long> {
    List<StockScrapItem> findByDocumentId(Long documentId);
}
