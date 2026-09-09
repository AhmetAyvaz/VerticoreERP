package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 116 bölüm 4/20 - Teklif kalemi (ortak). */
@Getter
@Setter
@NoArgsConstructor
public class OfferItemDto {

    private Long id;
    private Long productId;
    private String productName;
    private BigDecimal quantity;
    private String unit;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
    private BigDecimal discountRate;
    /** bkz. test.md GAP-02 - ikinci kademe yüzde iskonto. */
    private BigDecimal discount2;
    /** bkz. test.md GAP-02 - satır bazında TL sabit iskonto. */
    private BigDecimal discountAmount;
    private BigDecimal lineTotal;
    // bkz. PROGRESS madde 155 FAZ 1 - teklif→sipariş izleme + Short-Close
    private BigDecimal orderedQuantity;
    private BigDecimal remainingOrderQuantity;
    private Boolean shortClosed;
    // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - dönüşümde taşınan ortak kalem alanları
    private java.math.BigDecimal discount3;
    private String lotNo;
    private String serialNo;
    private java.time.LocalDate expiryDate;
    private String lineNote;
    private String priceSource;

}
