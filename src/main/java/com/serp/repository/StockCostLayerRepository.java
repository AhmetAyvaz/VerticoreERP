package com.serp.repository;

import com.serp.domain.inventory.StockCostLayer;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockCostLayerRepository extends JpaRepository<StockCostLayer, Long> {

    /** FIFO tüketim sırası: en eski katman önce. */
    @Query("SELECT l FROM StockCostLayer l WHERE l.companyId = :companyId AND l.productId = :productId "
            + "AND l.qtyRemaining > 0 ORDER BY l.layerDate ASC, l.id ASC")
    List<StockCostLayer> findOpenFifo(@Param("companyId") Long companyId, @Param("productId") Long productId);

    @Query("SELECT l FROM StockCostLayer l WHERE l.companyId = :companyId AND l.qtyRemaining > 0")
    List<StockCostLayer> findAllOpen(@Param("companyId") Long companyId);
}
