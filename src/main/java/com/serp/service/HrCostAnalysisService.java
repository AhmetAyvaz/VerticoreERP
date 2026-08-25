package com.serp.service;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.repository.PayrollPeriodRepository;
import com.serp.web.dto.report.HrCostAnalysisResponseDto;
import com.serp.web.dto.report.HrCostAnalysisResponseDto.DepartmentCostRowDto;
import com.serp.web.dto.report.HrCostAnalysisResponseDto.MonthlyTrendRowDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.D (Personel Maliyet &
 * Departman Analizi). {@link com.serp.domain.hr.PayrollLine}lardan (dönem/durumdan BAĞIMSIZ -
 * DRAFT VEYA POSTED_TO_FINANCE, ikisi de sayılır; bu bir PLANLAMA/ANALİZ raporudur, Finansa
 * tahakkuk şartı ARANMAZ) departman bazında ve aylık trend olarak toplanır.
 */
@Service
public class HrCostAnalysisService {

    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final EmployeeRepository employeeRepository;

    public HrCostAnalysisService(
            PayrollPeriodRepository payrollPeriodRepository, PayrollLineRepository payrollLineRepository, EmployeeRepository employeeRepository) {
        this.payrollPeriodRepository = payrollPeriodRepository;
        this.payrollLineRepository = payrollLineRepository;
        this.employeeRepository = employeeRepository;
    }

    public HrCostAnalysisResponseDto analyze(Long companyId, LocalDate start, LocalDate end) {
        Map<Long, Employee> employeesById = new HashMap<>();
        employeeRepository.findByCompanyId(companyId).forEach(e -> employeesById.put(e.getId(), e));

        List<PayrollPeriod> periods = payrollPeriodRepository.findByCompanyId(companyId).stream()
                .filter(p -> {
                    LocalDate periodDate = YearMonth.of(p.getPeriodYear(), p.getPeriodMonth()).atDay(1);
                    return !periodDate.isBefore(YearMonth.from(start).atDay(1)) && !periodDate.isAfter(YearMonth.from(end).atEndOfMonth());
                })
                .toList();

        Map<String, DepartmentAgg> byDepartment = new HashMap<>();
        Map<String, BigDecimal> byMonth = new HashMap<>();
        BigDecimal totalCost = BigDecimal.ZERO;
        BigDecimal totalOvertimePrim = BigDecimal.ZERO;

        for (PayrollPeriod period : periods) {
            String monthLabel = period.getPeriodYear() + "-" + String.format("%02d", period.getPeriodMonth());
            for (PayrollLine line : payrollLineRepository.findByPayrollPeriodId(period.getId())) {
                Employee employee = employeesById.get(line.getEmployeeId());
                String department = employee != null && employee.getDepartment() != null && !employee.getDepartment().isBlank()
                        ? employee.getDepartment()
                        : "Tanımsız";
                DepartmentAgg agg = byDepartment.computeIfAbsent(department, k -> new DepartmentAgg());
                agg.employeeIds.add(line.getEmployeeId());
                agg.netSalary = agg.netSalary.add(line.getNetSalary());
                agg.overtimeBonus = agg.overtimeBonus.add(line.getOvertimeBonus());
                agg.sgkAndTax = agg.sgkAndTax.add(line.getSgkEmployer()).add(line.getTaxWithholding());
                agg.employerCost = agg.employerCost.add(line.getEmployerCost());

                byMonth.merge(monthLabel, line.getEmployerCost(), BigDecimal::add);
                totalCost = totalCost.add(line.getEmployerCost());
                totalOvertimePrim = totalOvertimePrim.add(line.getOvertimeBonus());
            }
        }

        List<DepartmentCostRowDto> departmentRows = new ArrayList<>();
        for (Map.Entry<String, DepartmentAgg> e : byDepartment.entrySet()) {
            DepartmentAgg agg = e.getValue();
            BigDecimal budgetShare = totalCost.signum() == 0
                    ? BigDecimal.ZERO
                    : agg.employerCost.multiply(BigDecimal.valueOf(100)).divide(totalCost, 2, RoundingMode.HALF_UP);
            departmentRows.add(new DepartmentCostRowDto(
                    e.getKey(), agg.employeeIds.size(), agg.netSalary, agg.overtimeBonus, agg.sgkAndTax, agg.employerCost, budgetShare));
        }
        departmentRows.sort(Comparator.comparing(DepartmentCostRowDto::getTotalEmployerCost).reversed());

        List<MonthlyTrendRowDto> monthlyTrend = byMonth.entrySet().stream()
                .map(e -> new MonthlyTrendRowDto(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(MonthlyTrendRowDto::getMonth))
                .toList();

        long activeEmployeeCount = employeesById.values().stream().filter(e -> e.getStatus() == EmployeeStatus.ACTIVE).count();
        BigDecimal avgCostPerEmployee = activeEmployeeCount == 0
                ? BigDecimal.ZERO
                : totalCost.divide(BigDecimal.valueOf(activeEmployeeCount), 2, RoundingMode.HALF_UP);
        DepartmentCostRowDto topDepartment = departmentRows.isEmpty() ? null : departmentRows.get(0);
        BigDecimal overtimeRatioPct = totalCost.signum() == 0
                ? BigDecimal.ZERO
                : totalOvertimePrim.multiply(BigDecimal.valueOf(100)).divide(totalCost, 2, RoundingMode.HALF_UP);

        return new HrCostAnalysisResponseDto(
                start,
                end,
                totalCost,
                avgCostPerEmployee,
                topDepartment == null ? null : topDepartment.getDepartment(),
                topDepartment == null ? BigDecimal.ZERO : topDepartment.getTotalEmployerCost(),
                overtimeRatioPct,
                departmentRows,
                monthlyTrend);
    }

    private static class DepartmentAgg {
        java.util.Set<Long> employeeIds = new java.util.HashSet<>();
        BigDecimal netSalary = BigDecimal.ZERO;
        BigDecimal overtimeBonus = BigDecimal.ZERO;
        BigDecimal sgkAndTax = BigDecimal.ZERO;
        BigDecimal employerCost = BigDecimal.ZERO;
    }
}
