package com.serp.web.dto.hr;

import com.serp.domain.hr.PayrollItemType;
import com.serp.domain.hr.PayrollTaxTreatment;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 237 FAZ 3 - "Bordro Kalem Tanımları" CRUD DTO'su. */
@Getter
@Setter
@NoArgsConstructor
public class PayrollItemDefinitionDto {
    private Long id;
    private String code;
    private String name;
    private PayrollItemType itemType;
    private PayrollTaxTreatment taxTreatment;
    private String exemptDailyCapParamKey;
    private String accountCode;
    private Boolean isActive;
    private Integer sortOrder;
}
