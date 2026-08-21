package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "invoice_items")
@Getter
@Setter
@NoArgsConstructor
public class InvoiceItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id")
    private Invoice invoice;

    @Column(name = "product_id")
    private Long productId;

    @Column(precision = 18, scale = 3, nullable = false)
    private BigDecimal quantity;

    @Column(name = "unit_price", precision = 18, scale = 2, nullable = false)
    private BigDecimal unitPrice;

    @Column(name = "discount_1", precision = 5, scale = 2)
    private BigDecimal discount1 = BigDecimal.ZERO;

    @Column(name = "discount_2", precision = 5, scale = 2)
    private BigDecimal discount2 = BigDecimal.ZERO;

    /** bkz. PROGRESS.md madde 39 (V18) - discount1/discount2 (yuzde) ile AYNI satirda birlikte
     * kullanilmaz; frontend '%' modundaysa discount1/discount2, 'TL' modundaysa bu alani doldurur. */
    @Column(name = "discount_amount", precision = 18, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "vat_rate", precision = 5, scale = 2)
    private BigDecimal vatRate = new BigDecimal("20");

    @Column(name = "withholding_rate", precision = 5, scale = 2)
    private BigDecimal withholdingRate = BigDecimal.ZERO;

    @Column(name = "line_total", precision = 18, scale = 2)
    private BigDecimal lineTotal;
}
