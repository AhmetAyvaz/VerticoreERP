package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-001/002/003]) - parti/seri stok kaydı. Bir ürünün bir
 * depodaki bir lot/seri numarasına ait el altındaki miktarı ve (varsa) son kullanma tarihi.
 * FEFO çıkış {@link com.serp.service.StockLotService} tarafından bu tablodan uygulanır.
 */
@Entity
@Table(name = "stock_lots")
@Getter
@Setter
@NoArgsConstructor
public class StockLot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "serial_no", length = 80)
    private String serialNo;

    @Column(name = "production_date")
    private LocalDate productionDate;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "qty_on_hand", precision = 18, scale = 3, nullable = false)
    private BigDecimal qtyOnHand = BigDecimal.ZERO;

    @Column(name = "supplier_batch_ref", length = 120)
    private String supplierBatchRef;

    /** ACTIVE | DEPLETED | BLOCKED | RECALLED */
    @Column(nullable = false, length = 15)
    private String status = "ACTIVE";

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
