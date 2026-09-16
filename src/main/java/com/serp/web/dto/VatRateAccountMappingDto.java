package com.serp.web.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class VatRateAccountMappingDto {
    private Long id;
    private String baseCode;
    private Integer ratePercent;
    private String targetAccountCode;
    private String targetAccountName;
    private Boolean isActive;
}
