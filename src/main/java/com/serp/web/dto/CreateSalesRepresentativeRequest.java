package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 117 - Plasiyer oluşturma isteği. {@code code} boşsa PLS-NNN atomik üretilir. */
@Getter
@Setter
@NoArgsConstructor
public class CreateSalesRepresentativeRequest {

    private String code;
    private String firstName;
    private String lastName;
    private String nationalId;
    private String employmentType;
    private String phone;
    private String email;
    private String region;
    private BigDecimal commissionRate;
    private Boolean isActive;
}
