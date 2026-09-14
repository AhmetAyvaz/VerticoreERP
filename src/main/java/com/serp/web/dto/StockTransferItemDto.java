package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class StockTransferItemDto {
    private Long id;
    private Long productId;
    /** Salt-okunur (yalnizca yanitta doldurulur) - GÖREV bölüm 2.B "Ürün Seçimi/Birim" alanları. */
    private String stockCode;
    private String productName;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal unitCost;
    /** bkz. PROGRESS madde 190 - lot takipli üründe kullanıcının seçtiği Lot No (boş = FEFO);
     * yanıtta GERÇEKTEN taşınan parti ile doldurulur (salt-okunur değil - girişte de kullanılır). */
    private String lotNo;
    private java.time.LocalDate expiryDate;
}
