package com.serp.web.wms;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Sevkiyat fişi kalemi DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class WmsOutboundItemDto {
    private Long id;
    private Long productId;
    private java.math.BigDecimal pickedQty;
    private java.math.BigDecimal packedQty;
    private String productName;
    private String unit;
    private BigDecimal expectedQty;
    private BigDecimal shippedQty;
    /** bkz. PROGRESS madde 168 - kullanıcı önceden belirtmişse taşınır; sevk tamamlanınca fiilen
     * tüketilen ilk lotun bilgisiyle üzerine yazılır. */
    private String lotNo;
    private String serialNo;
    private LocalDate expiryDate;
}
