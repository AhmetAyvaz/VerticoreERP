package com.serp.repository;

import com.serp.domain.inventory.StockMovement;
import com.serp.domain.inventory.StockMovementType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    List<StockMovement> findBySourceDocumentIdAndMovementType(Long sourceDocumentId, StockMovementType movementType);

    List<StockMovement> findByCompanyIdOrderByMovementDateDesc(Long companyId);

    boolean existsByProductId(Long productId);

    boolean existsByWarehouseId(Long warehouseId);

    /** bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt -
     * {@code StockCountingService#freezeSystemQuantities}. {@code products.current_stock} TÜM
     * depoların TOPLAMIdır (bkz. PROGRESS.md madde 40.H); belirli BİR deponun GERÇEK bakiyesi
     * yalnızca o depo için işlenmiş {@code stock_movements} satırlarının
     * SUM(quantity_in)-SUM(quantity_out) toplamıyla hesaplanabilir - bu sorgu TÜM ürünler için
     * (Product.currentStock'a HİÇ dokunmadan, salt-okunur) TEK sorguda bu toplamı döner. */
    @Query("SELECT sm.productId, COALESCE(SUM(sm.quantityIn), 0) - COALESCE(SUM(sm.quantityOut), 0) "
            + "FROM StockMovement sm WHERE sm.companyId = :companyId AND sm.warehouseId = :warehouseId "
            + "GROUP BY sm.productId")
    List<Object[]> sumBalanceByWarehouse(@Param("companyId") Long companyId, @Param("warehouseId") Long warehouseId);

    /** bkz. "DEPO TRANSFER FİŞİ MİMARİSİ..." master promptu bölüm 2.B "Mevcut Stok" rozeti -
     * {@link #sumBalanceByWarehouse}'in TEK ürün için sorgulanan hali (transfer modalının canlı
     * bakiye okuması bunun için tüm ürünleri çekmeye gerek duymaz). */
    @Query("SELECT COALESCE(SUM(sm.quantityIn), 0) - COALESCE(SUM(sm.quantityOut), 0) "
            + "FROM StockMovement sm WHERE sm.companyId = :companyId AND sm.warehouseId = :warehouseId AND sm.productId = :productId")
    java.math.BigDecimal sumBalanceByWarehouseAndProduct(
            @Param("companyId") Long companyId, @Param("warehouseId") Long warehouseId, @Param("productId") Long productId);

    /** e-Envanter: {@code before} anına kadar ürün bazlı net miktar (tüm depolar). Dizi: [productId, netQuantity]. */
    @Query("SELECT sm.productId, COALESCE(SUM(sm.quantityIn), 0) - COALESCE(SUM(sm.quantityOut), 0) FROM StockMovement sm "
            + "WHERE sm.companyId = :companyId AND sm.movementDate < :before GROUP BY sm.productId")
    List<Object[]> netQuantitiesBefore(@Param("companyId") Long companyId, @Param("before") java.time.LocalDateTime before);

    /** e-Envanter: {@code before} anına kadarki son hareketin ağırlıklı ortalama maliyeti. Dizi: [productId, runningAvgCost]. */
    @Query("SELECT sm.productId, sm.runningAvgCost FROM StockMovement sm WHERE sm.companyId = :companyId AND sm.movementDate < :before "
            + "AND sm.id = (SELECT MAX(s2.id) FROM StockMovement s2 WHERE s2.companyId = :companyId AND s2.productId = sm.productId AND s2.movementDate < :before)")
    List<Object[]> lastAvgCostsBefore(@Param("companyId") Long companyId, @Param("before") java.time.LocalDateTime before);
}
