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
    // bkz. UI/UX yeniden tasarım paketi madde 14 - yapılandırılmış depo adresi.
    private String addressCountry;
    private String addressCity;
    private String addressDistrict;
    private String addressNeighborhood;
    private String addressFull;
    private String addressPostalCode;
    private String responsibleName;
    private String responsiblePhone;
    private String responsibleEmail;
    private Boolean isDefault;
    private Boolean isActive;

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
