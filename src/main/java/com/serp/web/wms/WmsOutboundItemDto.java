package com.serp.web.wms;

import java.math.BigDecimal;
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
    private String productName;
    private String unit;
    private BigDecimal expectedQty;
    private BigDecimal shippedQty;
}
