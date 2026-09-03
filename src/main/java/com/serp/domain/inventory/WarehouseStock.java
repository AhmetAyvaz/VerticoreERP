package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 131 (test.md GAP-07 / LOGIC-19 / CODE-05) - DEPO-BAZLI stok bakiyesi.
 * {@code products.current_stock} (tek skaler) GENEL toplam olarak KALIR (tüm raporlar onu
 * kullanır); bu tablo aynı toplamı depo kırılımında tutar. {@code stock_movements}'a yazılan
 * her hareket burada da (varış/kaynak deposu) güncellenir; depo transferinde W1'den düşer,
 * W2'ye eklenir - genel toplam net sıfır kalır ama depo bakiyeleri doğru izlenir.
 */
@Entity
@Table(name = "warehouse_stock")
@Getter
@Setter
@NoArgsConstructor
public class WarehouseStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity = BigDecimal.ZERO;

    @Column(name = "qty_reserved", nullable = false, precision = 18, scale = 3)
    private BigDecimal qtyReserved = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - INV_COST_PER_WAREHOUSE=true ise bu
     * deponun kendi hareketli ortalama maliyeti / son maliyeti. */
    @Column(name = "moving_avg_cost", precision = 18, scale = 4, nullable = false)
    private BigDecimal movingAvgCost = BigDecimal.ZERO;
    @Column(name = "last_cost", precision = 18, scale = 4, nullable = false)
    private BigDecimal lastCost = BigDecimal.ZERO;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
