package com.serp.web.dto;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class JournalEntryLineDto {
    private String accountCode;
    private String description;
    private BigDecimal debit;
    private BigDecimal credit;
}
