package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** PHASE 6 (Muhasebe Altyapısı) — bkz. GÖREV §42-45. {@code netResult} — Dönem Net Kârı/Zararı;
 * bkz. {@link com.serp.web.AccountingReportController#balanceSheet} `netResultAmount` ile
 * (AYNI periyot için) TUTARLI olması GEREKİR — ikisi de AYNI temel {@code computeProfitLoss
 * AccountNetSums()} yardımcısını kullanır (bkz. PROGRESS.md madde 54 doğrulama bölümü). */
@Getter
@Setter
public class IncomeStatementResponseDto {
    private LocalDate startDate;
    private LocalDate endDate;
    private List<IncomeStatementLineDto> lines;
    private BigDecimal netResult;
}
