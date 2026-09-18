package com.serp.web.dto.hr;

import com.serp.domain.hr.PayrollAccountMappingDimensionType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 238 FAZ 2 - "Personel Hesap Bağlantısı" CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class PayrollAccountMappingDto {
    private Long id;
    private PayrollAccountMappingDimensionType dimensionType;
    private Long dimensionValueId;
    /** Salt-okunur: dimensionValueId'nin okunabilir adı (personel adı ya da departman adı). */
    private String dimensionValueLabel;
    private String baseCode;
    /** Salt-okunur: {@code PayrollAccountRole.label()}. */
    private String baseCodeLabel;
    private String targetAccountCode;
    /** Salt-okunur: hedef hesap kodunun hesap planındaki adı. */
    private String targetAccountName;
    private Boolean isActive;
}
