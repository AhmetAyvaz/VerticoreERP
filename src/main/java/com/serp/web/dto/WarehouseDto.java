package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class WarehouseDto {
    private Long id;
    private Long companyId;
    private String warehouseName;
    private String warehouseType;
    private String warehouseCode;
    private String address;
    private String responsibleName;
    private String responsiblePhone;
    private String responsibleEmail;
    private Boolean isDefault;
    private Boolean isActive;
    /** bkz. PROGRESS madde 135 ([TC-DEPO-004]) - NULL/ALLOW/WARN_AND_ALLOW/BLOCK. */
    private String allowNegativeStock;

    // bkz. PROGRESS madde 141 - WMS Operasyon Kuralları (bkz. Warehouse.java yorumu - tamamen ek).
    private Boolean isLocationRequired;
    private Boolean hasInboundStaging;
    /** ORDER | INVOICE */
    private String inboundTriggerType;
    /** MANUAL | BARCODE */
    private String inboundEntryType;
    private Boolean hasOutboundStaging;
    /** ORDER | INVOICE */
    private String outboundTriggerType;
}
