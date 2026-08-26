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
}
