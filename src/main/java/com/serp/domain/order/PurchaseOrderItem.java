package com.serp.domain.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 17/18. Satın Alma Siparişi kalemi.
 * {@code received_quantity} / {@code invoiced_quantity} İŞ KURALIYLA {@code 0..quantity}.
 */
@Entity
@Table(name = "purchase_order_items")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private PurchaseOrder order;

    @Column(name = "product_id")
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(length = 20)
    private String unit;

    @Column(name = "unit_price", precision = 18, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate = new BigDecimal("20");

    @Column(name = "discount_rate", precision = 5, scale = 2)
    private BigDecimal discountRate = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 131 (test.md GAP-02) - ikinci kademe yüzde iskonto. */
    @Column(name = "discount2", precision = 5, scale = 2)
    private BigDecimal discount2 = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 157 - üçüncü kademe yüzde iskonto (Satış Siparişi ile simetrik). */
    @Column(name = "discount3", precision = 5, scale = 2)
    private BigDecimal discount3 = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 131 (test.md GAP-02) - satır bazında TL sabit iskonto (yüzdelerden SONRA). */
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 157 - İç Talep → Sipariş kısmi dönüşüm izleme kaynağı (FAZ 9 deseni). */
    @Column(name = "source_requisition_item_id")
    private Long sourceRequisitionItemId;

    @Column(name = "received_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal receivedQuantity = BigDecimal.ZERO;

    @Column(name = "invoiced_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal invoicedQuantity = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 129 BUG-5. */
    @Version
    @Column(nullable = false)
    private Long version;

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal max0(BigDecimal v) {
        return v.signum() < 0 ? BigDecimal.ZERO : v;
    }

    /** bkz. PROGRESS madde 161 FAZ 1 - {@link com.serp.domain.order.SalesOrderItem#getRemainingDeliveryQuantity()}
     * ile simetrik: kalan mal kabul edilebilir miktar. */
    @Transient
    public BigDecimal getRemainingReceiveQuantity() {
        return max0(nz(quantity).subtract(nz(receivedQuantity)));
    }

    /** bkz. PROGRESS madde 129 BUG-3 / madde 161 FAZ 1 - doğrudan sipariş→fatura (irsaliyesiz)
     * kalan faturalanabilir miktar: mal kabul VEYA fatura, hangisi daha çoksa ondan düşülür
     * (irsaliyeden gelen fatura ile doğrudan faturanın çifte sayımı önlenir). */
    @Transient
    public BigDecimal getRemainingInvoiceQuantity() {
        return max0(nz(quantity).subtract(nz(receivedQuantity).max(nz(invoicedQuantity))));
    }
}
