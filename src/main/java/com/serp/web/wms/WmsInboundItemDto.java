package com.serp.web.wms;

import java.math.BigDecimal;
import java.time.LocalDate;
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
    /** bkz. PROGRESS madde 168 - kaynak belgeden taşınır veya depo görevlisi Mal Kabul ekranında
     * kabul miktarıyla birlikte girer (bkz. WmsInboundController#setAcceptedQuantity). */
    private String lotNo;
    private String serialNo;
    private LocalDate productionDate;
    private LocalDate expiryDate;
    private String supplierBatchRef;
    /** bkz. PROGRESS madde 168 - frontend'in lot/seri/SKT giriş alanlarını yalnızca gerçekten
     * takipli üründe göstermesi için ("NONE" ise hiçbiri zorunlu değil). */
    private String trackingType;
    /** bkz. UI/UX Yeniden Tasarım Paketi madde 10 - yalnızca `/putaway/pending` ucunda doldurulur:
     * liste→detay akışının DETAY seviyesinde başlık bağlamını (Sipariş No/Cari) göstermek için. */
    private Long headerId;
    private String inboundNo;
    private String partyName;
}
