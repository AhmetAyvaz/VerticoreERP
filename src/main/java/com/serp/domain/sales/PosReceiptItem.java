package com.serp.domain.sales;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PosReceipt.java sınıf yorumu - fiş kalem satırı. */
@Entity
@Table(name = "sales_pos_receipt_items")
@Getter
@Setter
@NoArgsConstructor
public class PosReceiptItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "receipt_id", nullable = false)
    private Long receiptId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "quantity", nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "vat_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal vatRate;

    /** AMOUNT | PERCENT, null = iskontosuz. */
    @Column(name = "discount_type", length = 10)
    private String discountType;

    @Column(name = "discount_value", precision = 18, scale = 2)
    private BigDecimal discountValue;

    @Column(name = "net_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "vat_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "line_total", nullable = false, precision = 18, scale = 2)
    private BigDecimal lineTotal;

    /** bkz. PROGRESS madde 193 - lot/parti takipli üründe seçilen (boşsa satışta FEFO ile
     * belirlenen) parti; SERIAL'de miktar==1 tekil birim (bkz. {@link #serialNumbers} miktar>1
     * için). */
    @Column(name = "lot_no", length = 60)
    private String lotNo;

    @Column(name = "serial_no", length = 80)
    private String serialNo;

    @Column(name = "expiry_date")
    private java.time.LocalDate expiryDate;

    /** bkz. PROGRESS madde 193 - SERIAL takipli üründe miktar>1 için virgülle ayrılmış seri no
     * listesi (bkz. InvoiceItem.serialNumbers - madde 184/176 ile AYNI desen). */
    @Column(name = "serial_numbers", columnDefinition = "TEXT")
    private String serialNumbers;
}
