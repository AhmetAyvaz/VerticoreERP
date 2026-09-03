package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. {@link PurchaseRequisition} - talep kalemi. */
@Entity
@Table(name = "purchase_requisition_items")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseRequisitionItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "requisition_id", nullable = false)
    private Long requisitionId;

    @Column(name = "product_id")
    private Long productId;

    @Column(length = 300)
    private String description;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(length = 20)
    private String unit;

    @Column(name = "estimated_unit_price", nullable = false, precision = 18, scale = 2)
    private BigDecimal estimatedUnitPrice = BigDecimal.ZERO;
}
