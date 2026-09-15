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

    /** bkz. PROGRESS madde 202 - canlı bulgu: {@code StockCostService}'in depo-bazlı maliyet
     * güncellemesi eskiden {@code find()}+entity mutate+{@code save()} kalıbını kullanıyordu -
     * {@link #applyQuantityDelta}/{@link #applyReservedDelta} gibi native SQL yazımları
     * Hibernate'in persistence-context'ini (first-level cache/identity map) BYPASS ettiğinden,
     * AYNI transaction içinde aynı satır için birden fazla {@code find()} çağrısı ÖNCEKİ
     * çağrıdan kalan BAYAT (stale) entity'yi döndürüyordu; sonraki {@code save()} bu bayat
     * entity'nin TÜM alanlarını (quantity dahil) geri yazarak native UPSERT'in artırdığı miktarı
     * SİLİYORDU. Skaler projeksiyon (bu metodlar) entity HİÇ HİDRATE ETMEZ - identity map'e hiç
     * girmez, her zaman DOĞRUDAN veritabanından okur; {@link #updateCost} de yalnızca maliyet
     * kolonlarını hedefleyen dar bir UPDATE'tir, {@code quantity}'ye ASLA dokunmaz. */
    @Query("SELECT ws.quantity FROM WarehouseStock ws WHERE ws.companyId = :companyId AND ws.productId = :productId AND ws.warehouseId = :warehouseId")
    Optional<BigDecimal> findCurrentQuantity(
            @Param("companyId") Long companyId, @Param("productId") Long productId, @Param("warehouseId") Long warehouseId);

    @Query("SELECT ws.movingAvgCost FROM WarehouseStock ws WHERE ws.companyId = :companyId AND ws.productId = :productId AND ws.warehouseId = :warehouseId")
    Optional<BigDecimal> findCurrentMovingAvgCost(
            @Param("companyId") Long companyId, @Param("productId") Long productId, @Param("warehouseId") Long warehouseId);

    @Query("SELECT ws.lastCost FROM WarehouseStock ws WHERE ws.companyId = :companyId AND ws.productId = :productId AND ws.warehouseId = :warehouseId")
    Optional<BigDecimal> findCurrentLastCost(
            @Param("companyId") Long companyId, @Param("productId") Long productId, @Param("warehouseId") Long warehouseId);

    @Modifying
    @Query("UPDATE WarehouseStock ws SET ws.movingAvgCost = :avg, ws.lastCost = :lastCost "
            + "WHERE ws.companyId = :companyId AND ws.productId = :productId AND ws.warehouseId = :warehouseId")
    int updateCost(
            @Param("companyId") Long companyId, @Param("productId") Long productId, @Param("warehouseId") Long warehouseId,
            @Param("avg") BigDecimal avg, @Param("lastCost") BigDecimal lastCost);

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
