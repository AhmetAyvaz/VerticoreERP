package com.serp.web.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt bölüm 1 (Sayfa 1 - Stok
 * Sayım Fişleri Listesi) - `StockCountingDto`nun HAFİF (ürün satırları/personel kırılımı
 * OLMADAN) hâli; liste ekranında N adet fiş için N adet TAM detay (ve N adet {@code
 * stock_counting_items} agregasyon sorgusu) çekmek yerine yalnızca bu ekranın GERÇEKTEN
 * ihtiyaç duyduğu alanları taşır. */
@Getter
@Setter
public class StockCountingSummaryDto {
    private Long id;
    private String countingNumber;
    private String warehouseName;
    private Boolean isBlindCounting;
    private List<String> participantNames = new ArrayList<>();
    private LocalDateTime createdAt;
    private String status;
    private BigDecimal totalQuantity;
}
