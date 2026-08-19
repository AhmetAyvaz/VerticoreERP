package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class VehicleDto {
    private Long id;
    private Long companyId;
    private String plateNumber;
    private Long driverUserId;
    private Long warehouseId;
    private Boolean isActive;
}
