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
}
