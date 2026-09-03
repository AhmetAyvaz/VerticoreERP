package com.serp.domain.order;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 20 - Satın Alma Teklifi kalemi. */
@Entity
@Table(name = "purchase_offer_items")
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOfferItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "offer_id")
    private PurchaseOffer offer;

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
}
