package com.serp.domain.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "stock_movements")
@Getter
@Setter
@NoArgsConstructor
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", length = 30)
    private StockMovementType movementType;

    @Column(name = "source_document_id")
    private Long sourceDocumentId;

    @Column(name = "quantity_in", precision = 18, scale = 3)
    private BigDecimal quantityIn = BigDecimal.ZERO;

    @Column(name = "quantity_out", precision = 18, scale = 3)
    private BigDecimal quantityOut = BigDecimal.ZERO;

    @Column(name = "unit_cost", precision = 18, scale = 2)
    private BigDecimal unitCost;

    /** bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009]) - hareket anındaki hareketli ortalama
     * maliyet (giriş) veya çıkış birim maliyeti snapshot'ı. */
    @Column(name = "running_avg_cost", precision = 18, scale = 4)
    private BigDecimal runningAvgCost;

    @Column(name = "movement_date")
    private LocalDateTime movementDate;
}
