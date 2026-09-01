package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 117 - Plasiyer yanıt DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class SalesRepresentativeDto {

    private Long id;
    private String code;
    private String firstName;
    private String lastName;
    /** Salt-okunur türetilmiş - "Ad Soyad". */
    private String fullName;
    private String nationalId;
    private String employmentType;
    private String phone;
    private String email;
    private String region;
    private BigDecimal commissionRate;
    private Boolean isActive;
}
