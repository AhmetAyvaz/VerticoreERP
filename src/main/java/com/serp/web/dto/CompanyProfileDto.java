package com.serp.web.dto;

import lombok.Getter;
import lombok.Setter;

/** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing, Driver Management &
 * e-İrsaliye Visual Template" master prompt bölüm 4.1 - resmi GİB e-İrsaliye şablonunun
 * "Gönderen Firma Bilgileri" bloğu için salt-okunur şirket profili (V42). */
@Getter
@Setter
public class CompanyProfileDto {
    private Long id;
    private String name;
    private String taxNumber;
    private String taxOffice;
    private String address;
    private String phone;
    private String fax;
    private String email;
    private String website;
    private String mersisNo;
    private String tradeRegistryNo;
}
