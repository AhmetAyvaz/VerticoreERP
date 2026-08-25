package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt bölüm 3 - "Personel
 * Detayı: Hangi personelin hangi üründen kaç adet saydığı kırılım (Tab / Accordion)". Frontend
 * bu düz listeyi {@code userName} bazında gruplayıp sekmelere/akordiyona dağıtır. */
@Getter
@Setter
public class StockCountingParticipantItemDto {
    private Long userId;
    private String userName;
    private Long productId;
    private String stockCode;
    private String productName;
    private String unit;
    private BigDecimal quantity;
}
