package com.serp.repository;

import com.serp.domain.inventory.StockScrapDocument;
import com.serp.domain.inventory.StockScrapItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockScrapRepository extends JpaRepository<StockScrapDocument, Long> {
    List<StockScrapDocument> findByCompanyIdOrderByDocumentDateDescIdDesc(Long companyId);
    boolean existsByCompanyIdAndDocumentNo(Long companyId, String documentNo);
}
