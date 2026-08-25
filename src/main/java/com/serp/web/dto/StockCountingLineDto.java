package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - "Kör Sayım İzolasyonu":
 * {@link #systemQuantity} yalnızca `/diff-analysis` (COMPLETED sonrası) yanıtlarında dolu
 * gelir; `/scanner` (DRAFT) yanıtlarında bilinçli olarak HİÇ set edilmez (bkz.
 * StockCountingController#toLineDto `includeSystemQuantity` parametresi). */
@Getter
@Setter
public class StockCountingLineDto {
    private Long id;
    private Long productId;
    private String stockCode;
    private String productName;
    private String unit;
    private String barcode;
    private BigDecimal countedQuantity;
    private BigDecimal systemQuantity;
    private BigDecimal unitCost;
}
