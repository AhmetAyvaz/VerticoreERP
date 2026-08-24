package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. Driver entity (PROGRESS.md madde 73). */
@Getter
@Setter
@NoArgsConstructor
public class DriverDto {
    private Long id;
    private String driverFullName;
    private String driverNationalId;
    private String defaultPlate;
    private String carrierType;
    private String carrierTitle;
    private String carrierTaxOrNationalId;
    private Boolean isActive;
}
