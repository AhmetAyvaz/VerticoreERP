package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 117 - Plasiyer güncelleme isteği. {@code code} kimlik alanıdır,
 * güncellemede DEĞİŞMEZ (diğer "kod kilitli" formlarla aynı desen). */
@Getter
@Setter
@NoArgsConstructor
public class UpdateSalesRepresentativeRequest {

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
