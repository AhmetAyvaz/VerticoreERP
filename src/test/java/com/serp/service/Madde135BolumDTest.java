package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PayrollLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 BÖLÜM D - SGK teşviki + yemek/yol yardımı bordro motoru bağlantısı,
 * yasal izin türü kuralları (yasal gün / cinsiyet kısıtı), yıllık izin hak ediş (50 yaş üstü min 20).
 */
@SpringBootTest
@Transactional
class Madde135BolumDTest {

    private static final Long COMPANY = 1L;

    @Autowired PayrollService payrollService;
    @Autowired LeaveRequestService leaveRequestService;
    @Autowired EmployeeService employeeService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollLineRepository payrollLineRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void payroll_appliesMealTransportAllowanceAndSgkIncentive_balancedJournal() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M135D-P-" + (seq++));
        e.setFullName("Yardım/Teşvik Test");
        e.setHireDate(LocalDate.of(2020, 1, 1));
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("50000"));
        e.setBaseNetSalary(new BigDecimal("39000"));
        e.setMealAllowanceDaily(new BigDecimal("300"));       // 240 istisna + 60 vergiye tabi
        e.setTransportAllowanceDaily(new BigDecimal("100"));   // 126 istisna → tamamı istisna
        e.setSgkIncentiveCode("5510");
        Long empId = employeeRepository.save(e).getId();

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2032, 4);
        PayrollLine line = payrollLineRepository.findByPayrollPeriodId(period.getId()).stream()
                .filter(l -> l.getEmployeeId().equals(empId)).findFirst().orElseThrow();

        assertThat(line.getMealAllowance()).isEqualByComparingTo("9000.00");        // 300 × 30
        assertThat(line.getTransportAllowance()).isEqualByComparingTo("3000.00");   // 100 × 30
        assertThat(line.getSgkIncentiveAmount()).isGreaterThan(BigDecimal.ZERO);    // 5 puan indirim
        // yevmiye dengesi yapısal: employerCost = netPayable + 361 + 360
        assertThat(line.getEmployerCost()).isEqualByComparingTo(
                line.getNetPayable().add(line.getSgkEmployer()).add(line.getTaxWithholding()));

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
    }

    @Test
    void leaveTypeRule_enforcesStatutoryDaysAndGenderRestriction() {
        Employee kadin = new Employee();
        kadin.setCompanyId(COMPANY);
        kadin.setEmployeeNo("M135D-L-" + (seq++));
        kadin.setFullName("İzin Test K");
        kadin.setHireDate(LocalDate.of(2021, 1, 1));
        kadin.setGender("K");
        Long kadinId = employeeRepository.save(kadin).getId();

        // Evlilik izni yasal üst sınır 3 gün (V121 seed) → 5 takvim günü talebi reddedilir.
        LeaveRequest evlilik = new LeaveRequest();
        evlilik.setEmployeeId(kadinId);
        evlilik.setLeaveType("EVLILIK");
        evlilik.setStartDate(LocalDate.of(2032, 6, 1));
        evlilik.setEndDate(LocalDate.of(2032, 6, 5));
        assertThatThrownBy(() -> leaveRequestService.create(COMPANY, evlilik))
                .isInstanceOf(BusinessRuleViolationException.class);

        // Babalık (DOGUM) izni yalnızca erkek personel için (V121 seed gender_restriction=E).
        LeaveRequest babalik = new LeaveRequest();
        babalik.setEmployeeId(kadinId);
        babalik.setLeaveType("DOGUM");
        babalik.setStartDate(LocalDate.of(2032, 7, 1));
        babalik.setEndDate(LocalDate.of(2032, 7, 3));
        assertThatThrownBy(() -> leaveRequestService.create(COMPANY, babalik))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void annualLeaveEntitlement_isAtLeast20_forEmployeeOver50() {
        Employee kidemli = new Employee();
        kidemli.setCompanyId(COMPANY);
        kidemli.setEmployeeNo("M135D-A-" + (seq++));
        kidemli.setFullName("50+ Test");
        kidemli.setHireDate(LocalDate.of(2023, 1, 1));   // kıdem < 5 yıl → normalde 14
        kidemli.setBirthDate(LocalDate.of(1970, 1, 1));  // 50 yaş üstü → en az 20

        int days = employeeService.annualLeaveEntitlementDays(kidemli, LocalDate.of(2026, 1, 1));
        assertThat(days).isEqualTo(20);
    }
}
