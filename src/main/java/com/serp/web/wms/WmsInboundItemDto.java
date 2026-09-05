package com.serp.web.wms;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 141 - WMS Mal Kabul fişi kalemi DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class WmsInboundItemDto {
    private Long id;
    private Long productId;
    private String productName;
    private String unit;
    private BigDecimal expectedQty;
    private BigDecimal acceptedQty;
    private Long targetLocationId;
    private String targetLocationCode;
    /** Yalnızca `/putaway/pending` ucunda doldurulur - hedef lokasyonun hangi depoya ait olması
     * gerektiğini (SearchableSelect filtresi için) bildirir. */
    private Long warehouseId;
    private String warehouseName;
}
