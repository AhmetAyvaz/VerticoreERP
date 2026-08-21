package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class InvoiceItemDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discount1;
    private BigDecimal discount2;
    private BigDecimal discountAmount;
    private BigDecimal vatRate;
    private BigDecimal withholdingRate;
    private BigDecimal lineTotal;
    /** bkz. GÖREV bölüm 4 (madde 46) - Ikincil Birim secilince gonderilen carpan (Ana Birim'de 1). */
    private BigDecimal unitMultiplier;
    private Boolean isSecondaryUnit;

    /** bkz. GÖREV bölüm 4 (madde 48) - DeliveryNoteItemDto ile AYNI; salt-okunur, ham `productId`
     * gösterimi yerine sunucu tarafında (N+1-önleyici toplu sorgu ile) çözülür. */
    private String stockCode;
    private String productName;
    private String unit;
    private BigDecimal vatAmount;
}
