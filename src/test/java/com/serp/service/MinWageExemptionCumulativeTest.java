package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.PayrollPeriodStatus;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.repository.PayrollPeriodRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md IK-04 - asgari ücret GV istisnasının kümülatif tabanı gerçek bordro aylarından hesaplanır. Eskiden "(ay sırası
 * − 1) × güncel asgari ücret matrahı" kullanılıyordu: Temmuz'da işe giren personelin Eylül bordrosunda 8 ay sayılıyor,
 * istisna daha yüksek dilimden (fazla) hesaplanıyordu.
 */
@SpringBootTest
@Transactional
class MinWageExemptionCumulativeTest {

    private static final Long COMPANY = 1L;
    private static final int YEAR = 2041;

    @Autowired PayrollService payrollService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollPeriodRepository payrollPeriodRepository;
    @Autowired PayrollLineRepository payrollLineRepository;
    @Autowired SystemParameterService systemParameterService;

    private void priorLine(Long employeeId, int month) {
        PayrollPeriod p = payrollPeriodRepository.findByCompanyIdAndPeriodYearAndPeriodMonth(COMPANY, YEAR, month)
                .orElseGet(() -> {
                    PayrollPeriod np = new PayrollPeriod();
                    np.setCompanyId(COMPANY);
                    np.setPeriodYear(YEAR);
                    np.setPeriodMonth(month);
                    np.setStatus(PayrollPeriodStatus.DRAFT);
                    np.setCreatedAt(LocalDateTime.now());
                    return payrollPeriodRepository.saveAndFlush(np);
                });
        PayrollLine l = new PayrollLine();
        l.setPayrollPeriodId(p.getId());
        l.setEmployeeId(employeeId);
        l.setIncomeTaxBase(new BigDecimal("170000.00"));
        payrollLineRepository.saveAndFlush(l);
    }

    @Test
    void midYearHire_countsOnlyTheMonthsActuallyPaid() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("MW-" + (System.nanoTime() % 1_000_000));
        e.setFullName("IK04 Yıl İçi Giriş " + System.nanoTime());
        e.setEmploymentType("TAM_ZAMANLI");
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("200000.00"));
        e.setBaseNetSalary(BigDecimal.ZERO);
        e.setBesStatus("HARIC");
        e.setStatus(EmployeeStatus.ACTIVE);
        e.setHireDate(LocalDate.of(YEAR, 7, 1));
        e = employeeRepository.saveAndFlush(e);
        priorLine(e.getId(), 7);
        priorLine(e.getId(), 8);

        Long empId = e.getId();
        PayrollPeriod september = payrollService.generatePeriod(COMPANY, YEAR, 9);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(september.getId()).stream()
                .filter(l -> empId.equals(l.getEmployeeId())).findFirst().orElseThrow();

        LocalDate at = LocalDate.of(YEAR, 9, 30);
        BigDecimal minWage = new BigDecimal(systemParameterService.getString(COMPANY, "HR_MIN_WAGE_GROSS", "0"));
        BigDecimal sgkRate = new BigDecimal(systemParameterService.getString(COMPANY, "HR_SGK_EMPLOYEE_RATE", "14"));
        BigDecimal unempRate = new BigDecimal(systemParameterService.getString(COMPANY, "HR_UNEMPLOYMENT_EMPLOYEE_RATE", "1"));
        BigDecimal mwBase = minWage.subtract(pct(minWage, sgkRate)).subtract(pct(minWage, unempRate));
        String brackets = payrollService.incomeTaxBrackets(COMPANY, at);

        BigDecimal realCum = mwBase.multiply(BigDecimal.valueOf(2)); // yalnız Temmuz + Ağustos
        BigDecimal expected = LegalPayrollEngine.progressiveIncomeTax(realCum.add(mwBase), brackets)
                .subtract(LegalPayrollEngine.progressiveIncomeTax(realCum, brackets));
        BigDecimal oldCum = mwBase.multiply(BigDecimal.valueOf(8)); // eski formül: (9 − 1) ay
        BigDecimal old = LegalPayrollEngine.progressiveIncomeTax(oldCum.add(mwBase), brackets)
                .subtract(LegalPayrollEngine.progressiveIncomeTax(oldCum, brackets));

        assertThat(minWage).isPositive();
        assertThat(line.getMinwageIncomeTaxExemption()).isEqualByComparingTo(expected.setScale(2, RoundingMode.HALF_UP));
        assertThat(expected).isNotEqualByComparingTo(old); // senaryo gerçekten ayrışıyor (dilim geçişi)
    }

    private static BigDecimal pct(BigDecimal amount, BigDecimal rate) {
        return amount.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }
}
