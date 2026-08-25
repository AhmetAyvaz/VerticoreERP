package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.D. KPI kartları için
 * cari döneme ait 5 özet alan ({@code netSales}/{@code cogs}/{@code grossProfit}/
 * {@code grossMarginPct}/{@code operatingExpenses}/{@code netProfit}) düz alanlar olarak da
 * tekrarlanır - accordion tablosundaki {@code lines}i tekrar toplamaya gerek kalmadan frontend
 * KPI kartlarını doğrudan besler. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProfitLossStatementResponseDto {
    private LocalDate startDate;
    private LocalDate endDate;
    private LocalDate comparisonStartDate;
    private LocalDate comparisonEndDate;
    private List<ProfitLossStatementLineDto> lines;
    private BigDecimal netSales;
    private BigDecimal cogs;
    private BigDecimal grossProfit;
    private BigDecimal grossMarginPct;
    private BigDecimal operatingExpenses;
    private BigDecimal netProfit;
}
