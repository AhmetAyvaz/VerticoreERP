package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class DeliveryNoteItemDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private String notes;
    /** bkz. GÖREV bölüm 4 (madde 46) - bkz. InvoiceItemDto.unitMultiplier ile AYNI. */
    private BigDecimal unitMultiplier;
    private Boolean isSecondaryUnit;

    /** bkz. GÖREV bölüm 3 (madde 48) - satır tablosundaki ham `productId` gösterimi kaldırıldı;
     * salt-okunur, sunucu tarafında (N+1-önleyici toplu sorgu ile) çözülür. */
    private String stockCode;
    private String productName;
    private String unit;
}
