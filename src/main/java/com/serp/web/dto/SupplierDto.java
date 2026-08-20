package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class SupplierDto {
    private Long id;
    private Long companyId;
    private String supplierCode;
    private String companyName;
    private String taxNumber;
    private String taxOffice;
    private String country;
    private String city;
    private String district;
    private String fullAddress;
    private String email;
    private String phone;
    private String postalCode;
    private Boolean isEfaturaUser;
    private String iban;
    private BigDecimal balance;
    private Boolean isActive;
}
