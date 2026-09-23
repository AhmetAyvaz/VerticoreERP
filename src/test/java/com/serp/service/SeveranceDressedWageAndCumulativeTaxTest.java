package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.PayrollPeriodStatus;
import com.serp.domain.hr.SeveranceCalculation;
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
 * test.md IK-01 (kıdem/ihbar tabanı giydirilmiş brüt; net sözleşmede net ≠ brüt) ve IK-03 (ihbar/izin gelir vergisi
 * yıl içi kümülatif matrahın üstünden).
 */
@SpringBootTest
@Transactional
class SeveranceDressedWageAndCumulativeTaxTest {

    private static final Long COMPANY = 1L;
    private static final Long USER = 1L;

    @Autowired SeveranceService severanceService;
    @Autowired PayrollService payrollService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollPeriodRepository payrollPeriodRepository;
    @Autowired PayrollLineRepository payrollLineRepository;

    private Employee employee(String salaryType, String net, String gross, String mealDaily, String transportDaily) {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("SEV-" + (System.nanoTime() % 1_000_000));
        e.setFullName("Tazminat Test " + System.nanoTime());
        e.setEmploymentType("TAM_ZAMANLI");
        e.setSalaryType(salaryType);
        e.setBaseNetSalary(new BigDecimal(net));
        e.setGrossSalary(new BigDecimal(gross));
        e.setMealAllowanceDaily(new BigDecimal(mealDaily));
        e.setTransportAllowanceDaily(new BigDecimal(transportDaily));
        e.setBesStatus("HARIC");
        e.setStatus(EmployeeStatus.ACTIVE);
        e.setHireDate(LocalDate.of(2019, 1, 1));
        return employeeRepository.saveAndFlush(e);
    }

    private SeveranceCalculation calc(Employee e, LocalDate exit, int leaveDays) {
        return severanceService.calculate(COMPANY, USER, new SeveranceService.Request(
                e.getId(), exit, "ISVEREN_FESIH", null, true, true, leaveDays));
    }

    @Test
    void netContract_usesGrossEquivalent_notTheNetAmount() {
        Employee e = employee("NET", "45000.00", "0", "0", "0");
        LocalDate exit = LocalDate.of(2026, 6, 30);
        SeveranceCalculation s = calc(e, exit, 0);

        BigDecimal expectedBare = payrollService.grossEquivalentOfNet(COMPANY, e, exit);
        assertThat(expectedBare).isGreaterThan(new BigDecimal("50000")); // net 45.000'in brütü belirgin biçimde yüksek
        assertThat(s.getBareGrossWage()).isEqualByComparingTo(expectedBare);
        assertThat(s.getGrossWageBase()).isEqualByComparingTo(expectedBare);
        // İhbar (tavansız) giydirilmiş brütün günlüğü üzerinden - eskiden 45.000/30 idi.
        BigDecimal daily = expectedBare.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
        assertThat(s.getNoticeGross()).isEqualByComparingTo(
                daily.multiply(BigDecimal.valueOf(7L * s.getNoticeWeeks())).setScale(2, RoundingMode.HALF_UP));
        assertThat(s.getNoticeGross()).isGreaterThan(new BigDecimal("45000").divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(7L * s.getNoticeWeeks())));
    }

    @Test
    void regularBenefits_areAddedForSeverance_butUnusedLeaveUsesBareWage() {
        Employee e = employee("GROSS", "0", "60000.00", "200.00", "100.00");
        SeveranceCalculation s = calc(e, LocalDate.of(2026, 6, 30), 10);

        assertThat(s.getBareGrossWage()).isEqualByComparingTo("60000.00");
        assertThat(s.getRegularBenefitsMonthly()).isEqualByComparingTo("9000.00"); // (200+100) × 30
        assertThat(s.getGrossWageBase()).isEqualByComparingTo("69000.00");
        assertThat(s.getUnusedLeaveGross()).isEqualByComparingTo("20000.00"); // 60.000/30 × 10 - çıplak
    }

    @Test
    void noticeIncomeTax_continuesFromTheYearsCumulativeBase() {
        Employee e = employee("GROSS", "0", "60000.00", "0", "0");
        LocalDate exit = LocalDate.of(2026, 6, 30);
        BigDecimal priorBase = new BigDecimal("900000.00"); // yılın ilk ayları - %27/%35 dilimine taşımış
        PayrollPeriod p = new PayrollPeriod();
        p.setCompanyId(COMPANY);
        p.setPeriodYear(2026);
        p.setPeriodMonth(3);
        p.setStatus(PayrollPeriodStatus.DRAFT);
        p.setCreatedAt(LocalDateTime.now());
        p = payrollPeriodRepository.saveAndFlush(p);
        PayrollLine line = new PayrollLine();
        line.setPayrollPeriodId(p.getId());
        line.setEmployeeId(e.getId());
        line.setIncomeTaxBase(priorBase);
        payrollLineRepository.saveAndFlush(line);

        SeveranceCalculation s = calc(e, exit, 0);

        assertThat(s.getCumulativeTaxBaseBefore()).isEqualByComparingTo(priorBase);
        String brackets = payrollService.incomeTaxBrackets(COMPANY, exit);
        BigDecimal expected = LegalPayrollEngine.progressiveIncomeTax(priorBase.add(s.getNoticeGross()), brackets)
                .subtract(LegalPayrollEngine.progressiveIncomeTax(priorBase, brackets));
        BigDecimal fromZero = LegalPayrollEngine.progressiveIncomeTax(s.getNoticeGross(), brackets);
        assertThat(s.getNoticeIncomeTax()).isEqualByComparingTo(expected);
        assertThat(s.getNoticeIncomeTax()).isGreaterThan(fromZero); // eskiden sıfırdan (%15) başlıyordu
    }
}
