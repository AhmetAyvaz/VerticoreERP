package com.serp.repository;

import com.serp.domain.inventory.WarehouseStock;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * bkz. PROGRESS madde 131 (test.md GAP-07) - depo-bazlı stok. Bakiye mutasyonları ATOMİK
 * native {@code INSERT ... ON CONFLICT DO UPDATE} ile yapılır (satır yoksa oluşturur, varsa
 * delta uygular) - eşzamanlı hareketler birbirini beklemeden serileşir.
 */
public interface WarehouseStockRepository extends JpaRepository<WarehouseStock, Long> {

    List<WarehouseStock> findByCompanyIdAndProductId(Long companyId, Long productId);

    /** bkz. test.md REG-10 - StockMovementController depo-bazlı bakiye raporu (findAll().filter YERİNE). */
    List<WarehouseStock> findByCompanyId(Long companyId);

    Optional<WarehouseStock> findByCompanyIdAndProductIdAndWarehouseId(Long companyId, Long productId, Long warehouseId);

    /** bkz. ProductController#list - "depo seçildiğinde yalnızca o depoda gerçekten stoğu olan
     * ürünler listelensin" (Satış tarafı seçim ekranları) için ürün id kümesi. */
    List<WarehouseStock> findByCompanyIdAndWarehouseIdAndQuantityGreaterThan(Long companyId, Long warehouseId, BigDecimal quantity);

    @Modifying
    @Query(value = "INSERT INTO warehouse_stock (company_id, product_id, warehouse_id, quantity, qty_reserved, updated_at) "
            + "VALUES (:companyId, :productId, :warehouseId, :delta, 0, now()) "
            + "ON CONFLICT (company_id, product_id, warehouse_id) "
            + "DO UPDATE SET quantity = warehouse_stock.quantity + :delta, updated_at = now()", nativeQuery = true)
    int applyQuantityDelta(
            @Param("companyId") Long companyId,
            @Param("productId") Long productId,
            @Param("warehouseId") Long warehouseId,
            @Param("delta") BigDecimal delta);

    @Modifying
    @Query(value = "INSERT INTO warehouse_stock (company_id, product_id, warehouse_id, quantity, qty_reserved, updated_at) "
            + "VALUES (:companyId, :productId, :warehouseId, 0, :delta, now()) "
            + "ON CONFLICT (company_id, product_id, warehouse_id) "
            + "DO UPDATE SET qty_reserved = GREATEST(0, warehouse_stock.qty_reserved + :delta), updated_at = now()", nativeQuery = true)
    int applyReservedDelta(
            @Param("companyId") Long companyId,
            @Param("productId") Long productId,
            @Param("warehouseId") Long warehouseId,
            @Param("delta") BigDecimal delta);
}
