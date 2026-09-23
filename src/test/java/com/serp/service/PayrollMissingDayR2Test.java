package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.LeaveRequestRepository;
import com.serp.repository.PayrollLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md 2. tur Alan 3 (Bordro) BUG-R2-006 - eksik gün (ücretsiz izin) kesintisi
 * GROSS maaşlı personelde (baseNetSalary=0) her zaman SIFIR çıkıyordu → izinli günler tam ücretli.
 */
@SpringBootTest
@Transactional
class PayrollMissingDayR2Test {

    private static final Long COMPANY = 1L;

    @Autowired PayrollService payrollService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired LeaveRequestRepository leaveRequestRepository;
    @Autowired PayrollLineRepository payrollLineRepository;

    @Test
    void grossEmployee_unpaidLeave_producesMissingDayDeduction() {
        int y = 2039;
        int m = 3;
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("R2-" + (System.nanoTime() % 1_000_000));
        e.setFullName("R2 Gross Eksik Gün " + System.nanoTime());
        e.setEmploymentType("BELIRSIZ_SURELI");
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("60000.00"));
        e.setBaseNetSalary(BigDecimal.ZERO);
        e.setBesStatus("HARIC");
        e.setStatus(EmployeeStatus.ACTIVE);
        e.setHireDate(LocalDate.of(2030, 1, 1));
        e = employeeRepository.save(e);

        LeaveRequest lr = new LeaveRequest();
        lr.setCompanyId(COMPANY);
        lr.setEmployeeId(e.getId());
        lr.setLeaveType("UCRETSIZ");
        lr.setStartDate(LocalDate.of(y, m, 10));
        lr.setEndDate(LocalDate.of(y, m, 12)); // 3 gün
        lr.setTotalDays(new BigDecimal("3"));
        lr.setNetDays(new BigDecimal("3"));
        lr.setStatus(LeaveStatus.ONAYLANDI);
        leaveRequestRepository.save(lr);

        Long empId = e.getId();
        PayrollPeriod period = payrollService.generatePeriod(COMPANY, y, m);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> empId.equals(l.getEmployeeId()))
                .findFirst().orElseThrow();

        // 60000/30 = 2000/gün; 10-12 Mart aralığındaki net iş günü × 2000 (eskiden GROSS'ta HEP 0'dı).
        assertThat(line.getMissingDayDeduction()).isGreaterThanOrEqualTo(new BigDecimal("2000.00"));
        assertThat(line.getMissingDayDeduction()).isLessThanOrEqualTo(new BigDecimal("6000.00"));
        // 2000'in tam katı (gün × günlük ücret)
        assertThat(line.getMissingDayDeduction().remainder(new BigDecimal("2000.00")))
                .isEqualByComparingTo("0.00");

        // test.md IK-02 - eksik gün SAYISI satıra yazılır ve ücret/SGK/vergi ÇALIŞILAN GÜN üzerinden hesaplanır.
        BigDecimal missing = line.getMissingDays();
        assertThat(missing).isGreaterThan(BigDecimal.ZERO);
        assertThat(line.getWorkedDays()).isEqualByComparingTo(new BigDecimal("30").subtract(missing));
        BigDecimal proratedGross = new BigDecimal("60000.00").subtract(line.getMissingDayDeduction());
        assertThat(line.getGrossSalary()).isEqualByComparingTo(proratedGross);
        assertThat(line.getSgkEmployee()).isEqualByComparingTo(pct(proratedGross, "14"));
        assertThat(line.getStampTax()).isEqualByComparingTo(pct(proratedGross, "0.759"));
        // Net = brüt - yasal kesintiler; eksik gün tutarı net'ten AYRICA düşülmez (eskiden mükerrer kesiliyordu).
        BigDecimal expectedNet = line.getGrossSalary()
                .subtract(line.getSgkEmployee()).subtract(line.getUnemploymentEmployee())
                .subtract(line.getIncomeTax().subtract(line.getMinwageIncomeTaxExemption()).max(BigDecimal.ZERO))
                .subtract(line.getStampTax().subtract(line.getMinwageStampTaxExemption()).max(BigDecimal.ZERO));
        assertThat(line.getNetPayable()).isEqualByComparingTo(expectedNet);
    }

    /** test.md IK-02 - NET sözleşmede anlaşılan net çalışılan gün oranında ödenir (ondan brüte çıkılır). */
    @Test
    void netEmployee_unpaidLeave_paysNetForWorkedDays_withoutDoubleDeduction() {
        int y = 2039;
        int m = 4;
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("R2N-" + (System.nanoTime() % 1_000_000));
        e.setFullName("R2 Net Eksik Gün " + System.nanoTime());
        e.setEmploymentType("TAM_ZAMANLI");
        e.setSalaryType("NET");
        e.setBaseNetSalary(new BigDecimal("45000.00"));
        e.setBesStatus("HARIC");
        e.setStatus(EmployeeStatus.ACTIVE);
        e.setHireDate(LocalDate.of(2030, 1, 1));
        e = employeeRepository.save(e);

        LeaveRequest lr = new LeaveRequest();
        lr.setCompanyId(COMPANY);
        lr.setEmployeeId(e.getId());
        lr.setLeaveType("UCRETSIZ");
        lr.setStartDate(LocalDate.of(y, m, 14));
        lr.setEndDate(LocalDate.of(y, m, 16));
        lr.setTotalDays(new BigDecimal("3"));
        lr.setNetDays(new BigDecimal("3"));
        lr.setStatus(LeaveStatus.ONAYLANDI);
        leaveRequestRepository.save(lr);

        Long empId = e.getId();
        PayrollPeriod period = payrollService.generatePeriod(COMPANY, y, m);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> empId.equals(l.getEmployeeId())).findFirst().orElseThrow();

        BigDecimal worked = line.getWorkedDays();
        assertThat(line.getMissingDays()).isGreaterThan(BigDecimal.ZERO);
        BigDecimal expectedNet = new BigDecimal("45000.00").multiply(worked)
                .divide(new BigDecimal("30"), 2, java.math.RoundingMode.HALF_UP);
        assertThat(line.getNetPayable().subtract(expectedNet).abs()).isLessThanOrEqualTo(new BigDecimal("0.05"));
        assertThat(line.getMissingDayDeduction()).isEqualByComparingTo(new BigDecimal("45000.00").subtract(expectedNet));
    }

    private static BigDecimal pct(BigDecimal amount, String rate) {
        return amount.multiply(new BigDecimal(rate)).divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
    }
}
