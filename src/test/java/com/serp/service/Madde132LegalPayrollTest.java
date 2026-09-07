package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.SeveranceCalculation;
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
 * bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-001/002/005/017]) - yasal brütten hesap motoru
 * (SGK %14 + işsizlik %1, kümülatif GV, damga %0,759, asgari ücret istisnası) ve kıdem/ihbar
 * tazminatı; yevmiye fişi dengesi.
 */
@SpringBootTest
@Transactional
class Madde132LegalPayrollTest {

    private static final Long COMPANY = 1L;

    @Autowired PayrollService payrollService;
    @Autowired SeveranceService severanceService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollLineRepository payrollLineRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void engine_grossToNet_appliesSgkAndCumulativeIncomeTaxAndMinWageExemption() {
        String brackets2025 = "158000:15,330000:20,1200000:27,4300000:35,999999999:40";
        LegalPayrollEngine.Params p = new LegalPayrollEngine.Params(
                new BigDecimal("195041.40"), new BigDecimal("14"), new BigDecimal("1"),
                new BigDecimal("20.75"), new BigDecimal("2"), new BigDecimal("0.759"),
                brackets2025, new BigDecimal("26005.50"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("3"), BigDecimal.ONE);

        LegalPayrollEngine.Breakdown b = LegalPayrollEngine.computeFromGross(
                new BigDecimal("50000"), BigDecimal.ZERO, BigDecimal.ZERO, p);

        assertThat(b.sgkEmployee()).isEqualByComparingTo("7000.00");
        assertThat(b.unemploymentEmployee()).isEqualByComparingTo("500.00");
        assertThat(b.incomeTaxBase()).isEqualByComparingTo("42500.00");
        assertThat(b.incomeTax()).isEqualByComparingTo("6375.00");
        assertThat(b.minWageIncomeTaxExemption()).isEqualByComparingTo("3315.70");
        assertThat(b.stampTax()).isEqualByComparingTo("379.50");
        assertThat(b.netBeforeOtherDeductions()).isEqualByComparingTo("39258.58");
    }

    @Test
    void engine_grossUp_recoversGrossFromNet() {
        String brackets = "158000:15,330000:20,1200000:27,4300000:35,999999999:40";
        LegalPayrollEngine.Params p = new LegalPayrollEngine.Params(
                new BigDecimal("195041.40"), new BigDecimal("14"), new BigDecimal("1"),
                new BigDecimal("20.75"), new BigDecimal("2"), new BigDecimal("0.759"),
                brackets, new BigDecimal("26005.50"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE);

        LegalPayrollEngine.Breakdown b = LegalPayrollEngine.grossUp(new BigDecimal("39258.58"), BigDecimal.ZERO, BigDecimal.ZERO, p);
        assertThat(b.gross()).isBetween(new BigDecimal("49950"), new BigDecimal("50050"));
        assertThat(b.netBeforeOtherDeductions()).isCloseTo(new BigDecimal("39258.58"), org.assertj.core.data.Offset.offset(new BigDecimal("1.00")));
    }

    @Test
    void payrollPeriod_generatesLegalLines_andPostsBalancedJournal() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M132-BP-" + (seq++));
        e.setFullName("Bordro Test");
        e.setHireDate(LocalDate.of(2020, 1, 1));
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("50000"));
        e.setBaseNetSalary(new BigDecimal("39000"));
        Long empId = employeeRepository.save(e).getId();

        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2031, 3);
        List<PayrollLine> lines = payrollLineRepository.findByPayrollPeriodId(period.getId());
        PayrollLine line = lines.stream().filter(l -> l.getEmployeeId().equals(empId)).findFirst().orElseThrow();

        assertThat(line.getGrossSalary()).isEqualByComparingTo("50000.00");
        assertThat(line.getSgkEmployee()).isEqualByComparingTo("7000.00");
        // 361 kovası = tüm SGK; 360 kovası = gelir+damga(-istisna)+BES+icra.
        assertThat(line.getEmployerCost()).isEqualByComparingTo(
                line.getNetPayable().add(line.getSgkEmployer()).add(line.getTaxWithholding()));

        PayrollPeriod posted = payrollService.postToFinance(COMPANY, period.getId(), 1L);
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
    }

    @Test
    void severance_computesKidemAndIhbar_withStampTaxOnly_forKidem() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M132-SV-" + (seq++));
        e.setFullName("Tazminat Test");
        e.setHireDate(LocalDate.of(2020, 1, 1));
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("40000"));
        e.setBaseNetSalary(new BigDecimal("30000"));
        Long empId = employeeRepository.save(e).getId();

        SeveranceCalculation s = severanceService.calculate(COMPANY, 1L, new SeveranceService.Request(
                empId, LocalDate.now(), "ISVEREN_FESHI", new BigDecimal("40000"),
                true, true, 5));

        // 5 tam yıl → kıdem ≈ 40000 × (1827/365) ; damga vergisi var, gelir vergisi YOK.
        assertThat(s.getSeveranceGross()).isGreaterThan(new BigDecimal("190000"));
        assertThat(s.getSeveranceStampTax()).isEqualByComparingTo(
                s.getSeveranceGross().multiply(new BigDecimal("0.00759")).setScale(2, java.math.RoundingMode.HALF_UP));
        // >3 yıl → 8 haftalık ihbar.
        assertThat(s.getNoticeWeeks()).isEqualTo(8);
        assertThat(s.getNoticeIncomeTax()).isGreaterThan(BigDecimal.ZERO);
        assertThat(s.getTotalNet()).isGreaterThan(BigDecimal.ZERO);

        SeveranceCalculation posted = severanceService.post(COMPANY, 1L, s.getId());
        JournalEntry entry = journalEntryRepository.findById(posted.getPostedJournalEntryId()).orElseThrow();
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(debit).isGreaterThan(BigDecimal.ZERO);
    }

    /**
     * bkz. test.md HC-15 - ihbar/izin tazminatı gelir vergisi artık düz %15 DEĞİL, HR_INCOME_TAX_BRACKETS
     * artan oranlı tarife. Yüksek tutarlı ihbarda vergi, düz %15'in ÜZERİNDE olmalı.
     */
    @Test
    void notice_incomeTax_isProgressive_notFlat15() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("M132-HC15-" + (seq++));
        e.setFullName("HC-15 Progresif GV");
        e.setHireDate(LocalDate.of(2010, 1, 1));   // >3 yıl → 8 haftalık ihbar
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("300000")); // yüksek ücret → ihbar tabanı üst dilimlere taşar
        e.setBaseNetSalary(new BigDecimal("200000"));
        Long empId = employeeRepository.save(e).getId();

        SeveranceCalculation s = severanceService.calculate(COMPANY, 1L, new SeveranceService.Request(
                empId, LocalDate.now(), "ISVEREN_FESHI", new BigDecimal("300000"),
                false, true, 0));

        BigDecimal flat15 = s.getNoticeGross().multiply(new BigDecimal("0.15")).setScale(2, java.math.RoundingMode.HALF_UP);
        assertThat(s.getNoticeGross()).isGreaterThan(new BigDecimal("400000")); // 300000/30*56 ≈ 560000
        assertThat(s.getNoticeIncomeTax())
                .as("artan oranlı GV, düz %%15'in üzerinde olmalı")
                .isGreaterThan(flat15);
        // Net = brüt - GV - damga; pozitif ve tutarlı.
        assertThat(s.getNoticeNet()).isEqualByComparingTo(
                s.getNoticeGross().subtract(s.getNoticeIncomeTax()).subtract(s.getNoticeStampTax()));
    }
}
