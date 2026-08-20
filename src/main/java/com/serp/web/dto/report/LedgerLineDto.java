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
public class LedgerLineDto {
    private String entryNumber;
    private LocalDate entryDate;
    private String description;
    private BigDecimal debit;
    private BigDecimal credit;
}
