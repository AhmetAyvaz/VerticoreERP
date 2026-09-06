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
    }
}
