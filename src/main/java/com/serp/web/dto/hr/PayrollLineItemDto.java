package com.serp.web.dto.hr;

import com.serp.domain.hr.PayrollItemType;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. PROGRESS madde 237 FAZ 3 - bir bordro satırına eklenmiş somut kalem. */
@Getter
@Setter
@NoArgsConstructor
public class PayrollLineItemDto {
    private Long id;
    private Long payrollLineId;
    private Long itemDefinitionId;
    /** Salt-okunur - N+1 önleyici tanım adı/tipi çözümü. */
    private String itemDefinitionName;
    private PayrollItemType itemType;
    private BigDecimal amount;
    private BigDecimal taxableAmount;
    private BigDecimal exemptAmount;
    private String note;
}
