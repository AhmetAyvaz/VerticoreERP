package com.serp.domain.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 4 - Satış Teklifi kalemi. */
@Entity
@Table(name = "sales_offer_items")
@Getter
@Setter
@NoArgsConstructor
public class SalesOfferItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "offer_id")
    private SalesOffer offer;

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

    // ── bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - dönüşümde taşınacak ortak kalem alanları ──
    /** 3. kademe yüzde iskonto (İsk1/İsk2'den SONRA, TL sabit iskontodan ÖNCE). */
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
    /** Fiyat kaynağı: LIST / CONTRACT / SPECIAL / MANUAL / LOCKED. */
    @Column(name = "price_source", length = 30)
    private String priceSource;

    /** bkz. PROGRESS madde 155 FAZ 1 - bu teklif kaleminden siparişe dönüştürülen toplam miktar. */
    @Column(name = "ordered_quantity", precision = 18, scale = 3, nullable = false)
    private BigDecimal orderedQuantity = BigDecimal.ZERO;

    /** bkz. PROGRESS madde 155 FAZ 1 - kalanı siparişe dönüştürülmeyecek: kalem kısa-kapatıldı. */
    @Column(name = "short_closed", nullable = false)
    private boolean shortClosed = false;

    /** Kalan sipariş edilebilir miktar; kısa-kapatıldıysa 0. */
    @Transient
    public BigDecimal getRemainingOrderQuantity() {
        if (shortClosed) {
            return BigDecimal.ZERO;
        }
        BigDecimal q = quantity == null ? BigDecimal.ZERO : quantity;
        BigDecimal o = orderedQuantity == null ? BigDecimal.ZERO : orderedQuantity;
        BigDecimal r = q.subtract(o);
        return r.signum() < 0 ? BigDecimal.ZERO : r;
    }
}
