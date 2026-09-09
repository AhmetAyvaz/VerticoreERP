package com.serp.domain.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. PROGRESS madde 116 bölüm 5/10. Satış Siparişi kalemi.
 * {@code dispatched_quantity} / {@code invoiced_quantity} İŞ KURALIYLA {@code 0..quantity}
 * aralığında tutulur (bkz. {@code SalesOrderToDeliveryNoteService} / {@code
 * SalesOrderToInvoiceService} - sipariş miktarından fazla sevk/fatura yapılamaz).
 */
@Entity
@Table(name = "sales_order_items")
@Getter
@Setter
@NoArgsConstructor
public class SalesOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private SalesOrder order;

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

    /** bkz. PROGRESS madde 131 (test.md GAP-02) - satır bazında TL sabit iskonto (yüzdelerden SONRA). */
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    @Column(name = "dispatched_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal dispatchedQuantity = BigDecimal.ZERO;

    @Column(name = "invoiced_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal invoicedQuantity = BigDecimal.ZERO;

    // ── bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - dönüşümde taşınacak ortak kalem alanları ──
    @Column(name = "discount3", precision = 5, scale = 2)
    private BigDecimal discount3 = BigDecimal.ZERO;
    @Column(name = "lot_no", length = 60)
    private String lotNo;
    @Column(name = "serial_no", length = 80)
    private String serialNo;
    @Column(name = "expiry_date")
    private java.time.LocalDate expiryDate;
    @Column(name = "line_note", length = 500)
    private String lineNote;
    @Column(name = "price_source", length = 30)
    private String priceSource;

    /** bkz. PROGRESS madde 155 FAZ 1 - "Belge Çağır" ile hangi teklif kaleminden aktarıldığı. */
    @Column(name = "source_offer_item_id")
    private Long sourceOfferItemId;

    /** bkz. PROGRESS madde 155 FAZ 1 - kalanı sevk/fatura edilmeyecek: kalem kısa-kapatıldı. */
    @Column(name = "short_closed", nullable = false)
    private boolean shortClosed = false;

    /** bkz. PROGRESS madde 129 BUG-5 - satır seviyesinde eşzamanlı miktar güncellemesi koruması. */
    @Version
    @Column(nullable = false)
    private Long version;

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal max0(BigDecimal v) {
        return v.signum() < 0 ? BigDecimal.ZERO : v;
    }

    /** Kalan sevk edilebilir miktar; kısa-kapatıldıysa 0. */
    @Transient
    public BigDecimal getRemainingDeliveryQuantity() {
        return shortClosed ? BigDecimal.ZERO : max0(nz(quantity).subtract(nz(dispatchedQuantity)));
    }

    /** Kalan faturalanabilir miktar; kısa-kapatıldıysa 0. */
    @Transient
    public BigDecimal getRemainingInvoiceQuantity() {
        return shortClosed ? BigDecimal.ZERO : max0(nz(quantity).subtract(nz(invoicedQuantity)));
    }
}
