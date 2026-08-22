package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.B) - İade Oluşturma
 * ekranının Otomatik Veri Yükleme kalem satırı: Ürün Adı/Satılan Miktar/Önceki İade/Birim
 * Fiyat/KDV %. */
@Getter
@Setter
public class ReturnPrefillItemDto {
    private Long productId;
    private String productName;
    private String unit;
    private BigDecimal soldQuantity;
    private BigDecimal previouslyReturnedQuantity;
    private BigDecimal unitPrice;
    private BigDecimal vatRate;
}
