package com.serp.web.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.D (Personel Maliyet &
 * Departman Analizi). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class HrCostAnalysisResponseDto {
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal totalCost;
    private BigDecimal avgCostPerEmployee;
    private String topDepartment;
    private BigDecimal topDepartmentCost;
    private BigDecimal overtimeRatioPct;
    private List<DepartmentCostRowDto> departments;
    private List<MonthlyTrendRowDto> monthlyTrend;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentCostRowDto {
        private String department;
        private int employeeCount;
        private BigDecimal totalNetSalary;
        private BigDecimal totalOvertimePrim;
        private BigDecimal totalSgkAndTax;
        private BigDecimal totalEmployerCost;
        private BigDecimal budgetSharePct;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MonthlyTrendRowDto {
        private String month;
        private BigDecimal totalEmployerCost;
    }
}
