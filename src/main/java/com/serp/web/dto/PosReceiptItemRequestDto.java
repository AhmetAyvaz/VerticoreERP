package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. GÖREV bölüm 2.C - sepet kalemi (Miktar/Birim Fiyat/KDV/Kalem bazlı İskonto). */
@Getter
@Setter
@NoArgsConstructor
public class PosReceiptItemRequestDto {
    private Long productId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
    private String discountType;
    private BigDecimal discountValue;
    /** bkz. PROGRESS madde 193 - lot/parti takipli üründe opsiyonel seçim (boşsa FEFO). */
    private String lotNo;
    /** bkz. PROGRESS madde 193 - SERIAL takipli üründe miktar==1 iken tekil seçim. */
    private String serialNo;
    /** bkz. PROGRESS madde 193 - SERIAL takipli üründe miktar>1 iken seçilen seri no listesi. */
    private java.util.List<String> serialNumbers;
}
