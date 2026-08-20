package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CashFlowRowDto {
    private LocalDate date;
    private BigDecimal expectedInflow;
    private BigDecimal expectedOutflow;
}
