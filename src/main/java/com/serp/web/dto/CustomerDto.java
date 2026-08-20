package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CustomerDto {
    private Long id;
    private Long companyId;
    private String customerCode;
    private String companyName;
    private String taxNumber;
    private String taxOffice;
    private String country;
    private String city;
    private String district;
    private String fullAddress;
    private String email;
    private String phone;
    private String iban;
    private String postalCode;
    private Boolean isEfaturaUser;
    private BigDecimal riskLimit;
    private String salesmanCode;
    private BigDecimal balance;
    private Boolean isActive;
}
