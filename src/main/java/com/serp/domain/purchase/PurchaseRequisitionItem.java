package com.serp.domain.purchase;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. {@link PurchaseRequisition} - talep kalemi. MALİ VERİ YOK (fiyat/tutar). */
@Entity
@Table(name = "purchase_requisition_items")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseRequisitionItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requisition_id", nullable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private PurchaseRequisition requisition;

    /** FK'ye salt-okunur erişim (repo sorguları + link servisi için). */
    @Column(name = "requisition_id", insertable = false, updatable = false)
    private Long requisitionId;

    public Long getRequisitionId() {
        return requisition != null ? requisition.getId() : requisitionId;
    }

    @Column(name = "product_id")
    private Long productId;

    @Column(length = 300)
    private String description;

    @Column(nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(length = 20)
    private String unit;

    /** bkz. PROGRESS madde 157 - İç Talep → Sipariş kısmi dönüşüm izleme (FAZ 9 deseni). */
    @Column(name = "ordered_quantity", nullable = false, precision = 18, scale = 3)
    private BigDecimal orderedQuantity = BigDecimal.ZERO;

    @Column(name = "short_closed", nullable = false)
    private boolean shortClosed = false;

    /** Kalan sipariş edilebilir miktar (kısa kapatıldıysa 0). */
    @Transient
    public BigDecimal getRemainingOrderQuantity() {
        if (shortClosed) {
            return BigDecimal.ZERO;
        }
        BigDecimal q = quantity == null ? BigDecimal.ZERO : quantity;
        BigDecimal o = orderedQuantity == null ? BigDecimal.ZERO : orderedQuantity;
        BigDecimal rem = q.subtract(o);
        return rem.signum() < 0 ? BigDecimal.ZERO : rem;
    }
}
