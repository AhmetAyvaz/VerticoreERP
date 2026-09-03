package com.serp.repository;

import com.serp.domain.inventory.StockLot;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockLotRepository extends JpaRepository<StockLot, Long> {

    List<StockLot> findByCompanyIdAndProductIdOrderByExpiryDateAscIdAsc(Long companyId, Long productId);

    /** FEFO sırası: SKT'si olan (en erken biten) önce, SKT'siz en sona, sonra giriş sırası. */
    @Query("SELECT l FROM StockLot l WHERE l.companyId = :companyId AND l.productId = :productId "
            + "AND (:warehouseId IS NULL OR l.warehouseId = :warehouseId) "
            + "AND l.status = 'ACTIVE' AND l.qtyOnHand > 0 "
            + "ORDER BY CASE WHEN l.expiryDate IS NULL THEN 1 ELSE 0 END, l.expiryDate ASC, l.id ASC")
    List<StockLot> findFefo(@Param("companyId") Long companyId, @Param("productId") Long productId,
            @Param("warehouseId") Long warehouseId);

    @Query("SELECT l FROM StockLot l WHERE l.companyId = :companyId AND l.productId = :productId "
            + "AND (:warehouseId IS NULL OR l.warehouseId = :warehouseId) "
            + "AND COALESCE(l.lotNo,'') = COALESCE(:lotNo,'') AND COALESCE(l.serialNo,'') = COALESCE(:serialNo,'')")
    Optional<StockLot> findIdentity(@Param("companyId") Long companyId, @Param("productId") Long productId,
            @Param("warehouseId") Long warehouseId, @Param("lotNo") String lotNo, @Param("serialNo") String serialNo);

    @Query("SELECT l FROM StockLot l WHERE l.companyId = :companyId AND l.status = 'ACTIVE' AND l.qtyOnHand > 0 "
            + "AND l.expiryDate IS NOT NULL AND l.expiryDate <= :threshold ORDER BY l.expiryDate ASC")
    List<StockLot> findExpiringOrExpired(@Param("companyId") Long companyId, @Param("threshold") LocalDate threshold);
}
