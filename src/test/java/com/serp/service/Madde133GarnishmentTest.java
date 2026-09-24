package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeGarnishment;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.repository.EmployeeGarnishmentRepository;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.PayrollLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - İcra/Nafaka kesintisi: İİK 83 net maaşın
 * 1/4 sınırı; NAFAKA istisna + öncelikli; dosya bakiyeleri tahakkukta düşülür.
 */
@SpringBootTest
@Transactional
class Madde133GarnishmentTest {

    private static final Long COMPANY = 1L;

    @Autowired PayrollService payrollService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired EmployeeGarnishmentRepository garnishmentRepository;
    @Autowired PayrollLineRepository payrollLineRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void garnishment_appliesQuarterLimit_withNafakaPriority_andDecrementsFiles() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M133G-" + (seq++));
        e.setFullName("Icra Test");
        e.setHireDate(LocalDate.of(2020, 1, 1));
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("50000"));
        e.setBaseNetSalary(new BigDecimal("39000"));
        Long empId = employeeRepository.save(e).getId();

        EmployeeGarnishment nafaka = new EmployeeGarnishment();
        nafaka.setCompanyId(COMPANY);
        nafaka.setEmployeeId(empId);
        nafaka.setFileNo("NAF-1");
        nafaka.setType("NAFAKA");
        nafaka.setMonthlyAmount(new BigDecimal("5000"));
        nafaka.setTotalAmount(new BigDecimal("60000"));
        nafaka.setRemainingAmount(new BigDecimal("60000"));
        nafaka.setPriority(1);
        garnishmentRepository.save(nafaka);

        EmployeeGarnishment diger = new EmployeeGarnishment();
        diger.setCompanyId(COMPANY);
        diger.setEmployeeId(empId);
        diger.setFileNo("ICR-1");
        diger.setType("DIGER");
        diger.setMonthlyAmount(new BigDecimal("20000"));
        diger.setTotalAmount(new BigDecimal("100000"));
        diger.setRemainingAmount(new BigDecimal("100000"));
        diger.setPriority(2);
        Long digerId = garnishmentRepository.save(diger).getId();

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 4);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> l.getEmployeeId().equals(empId)).findFirst().orElseThrow();

        // net ≈ 39258.58 → 1/4 ≈ 9814.65 ; toplam kesinti = 5000 (nafaka) + 9814.65 (diğer, sınırlı)
        // 2026 bordro parametreleri (V246: asgari ücret 33.030, yeni GV dilimleri) ile hesaplanan haciz kesintisi
        assertThat(line.getGarnishmentDeduction()).isBetween(new BigDecimal("15040"), new BigDecimal("15065"));
        // icra kesintisi 360 kovasına ve net'ten düşülmüş
        assertThat(line.getTaxWithholding()).isGreaterThanOrEqualTo(line.getGarnishmentDeduction());

        payrollService.postToFinance(COMPANY, period.getId(), 1L);

        EmployeeGarnishment nafakaAfter = garnishmentRepository.findById(nafaka.getId()).orElseThrow();
        EmployeeGarnishment digerAfter = garnishmentRepository.findById(digerId).orElseThrow();
        assertThat(nafakaAfter.getRemainingAmount()).isEqualByComparingTo("55000.00"); // 60000 - 5000
        assertThat(digerAfter.getRemainingAmount()).isLessThan(new BigDecimal("100000"));
    }
}
