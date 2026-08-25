package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt - artık {@code
 * stock_counting_items}teki (madde 88, append-only) TÜM katılımcı satırlarının {@link
 * #productId} bazında KONSOLİDE edilmiş (SUM) hâlidir - eskiden (madde 87) tek bir DB satırına
 * karşılık gelen {@code id} alanı bu yüzden kaldırıldı, {@link #productId} artık anahtar.
 *
 * <p>"Dinamik Stok Görünürlüğü" - {@link #systemQuantity} artık YALNIZCA "COMPLETED sonrası
 * dolu" DEĞİL: Kör Sayım'da hep boş kalır (dondurulmuş DAHİ olsa Sayfa 2/scanner'da hiç
 * gösterilmez); Açık Sayım'da sayım SÜRERKEN CANLI depo bakiyesini, TAMAMLANDIKTAN sonra ise
 * dondurulmuş anlık görüntüyü taşır (bkz. StockCountingService#buildLineDtos).
 */
@Getter
@Setter
public class StockCountingLineDto {
    private Long productId;
    private String stockCode;
    private String productName;
    private String unit;
    private String barcode;
    private BigDecimal countedQuantity;
    private BigDecimal systemQuantity;
    private BigDecimal unitCost;
}
