package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - FIFO maliyet kuyruğu katmanı. Her mal
 * girişi bir katman; çıkışta en eski katmandan ({@code layer_date, id}) tüketilir.
 */
@Entity
@Table(name = "stock_cost_layers")
@Getter
@Setter
@NoArgsConstructor
public class StockCostLayer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "source_movement_id")
    private Long sourceMovementId;

    @Column(name = "layer_date", nullable = false)
    private LocalDateTime layerDate = LocalDateTime.now();

    @Column(name = "qty_initial", precision = 18, scale = 3, nullable = false)
    private BigDecimal qtyInitial;

    @Column(name = "qty_remaining", precision = 18, scale = 3, nullable = false)
    private BigDecimal qtyRemaining;

    @Column(name = "unit_cost", precision = 18, scale = 4, nullable = false)
    private BigDecimal unitCost;
}
