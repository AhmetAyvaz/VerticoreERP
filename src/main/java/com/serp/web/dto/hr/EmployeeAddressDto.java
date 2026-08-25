package com.serp.web.dto.hr;

import lombok.Getter;
import lombok.Setter;

/** bkz. EmployeeAddress.java ile AYNI (V50). */
@Getter
@Setter
public class EmployeeAddressDto {
    private Long id;
    private String addressType;
    private String city;
    private String district;
    private String fullAddress;
    private String phone;
    private Boolean isDefault;
}
