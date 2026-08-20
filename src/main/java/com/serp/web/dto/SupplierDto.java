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
    private String email;
    private String phone;
    private Boolean isEfaturaUser;
    private String iban;
    private BigDecimal balance;
    private Boolean isActive;
}
