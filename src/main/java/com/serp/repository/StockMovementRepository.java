package com.serp.repository;

import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findBySourceDocumentIdAndMovementType(Long sourceDocumentId, StockMovementType movementType);

    List<StockMovement> findByCompanyIdOrderByMovementDateDesc(Long companyId);

    boolean existsByProductId(Long productId);

    boolean existsByWarehouseId(Long warehouseId);
}
