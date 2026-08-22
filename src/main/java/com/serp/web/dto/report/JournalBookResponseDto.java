package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** bkz. {@link JournalBookLineDto} ve {@link com.serp.web.AccountingReportController#journalBook}. */
@Getter
@Setter
public class JournalBookResponseDto {
    private LocalDate startDate;
    private LocalDate endDate;
    private List<JournalBookLineDto> lines;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private boolean balanced;
}
