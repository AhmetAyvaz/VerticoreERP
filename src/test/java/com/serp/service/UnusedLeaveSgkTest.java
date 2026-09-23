package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.hr.PayrollPeriodStatus;
import com.serp.domain.hr.SeveranceCalculation;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.repository.PayrollPeriodRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md IK-06 - kullanılmayan yıllık izin ücreti SGK primine tabidir (5510 m.80). Eskiden tazminat hesabı izin
 * ücretinden yalnız gelir/damga vergisi kesiyordu; SGK/işsizlik işçi payı kesilmiyor, işveren payı gider yazılmıyordu.
 */
@SpringBootTest
@Transactional
class UnusedLeaveSgkTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate EXIT = LocalDate.of(2043, 6, 30);

    @Autowired SeveranceService severanceService;
    @Autowired PayrollService payrollService;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired PayrollPeriodRepository payrollPeriodRepository;
    @Autowired PayrollLineRepository payrollLineRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    @Test
    void unusedLeavePay_isSubjectToEmployeeSgk_andTaxBaseExcludesIt() {
        Employee e = employee();
        SeveranceCalculation s = calc(e, 10);

        PayrollService.SgkRates rates = payrollService.sgkRates(COMPANY, EXIT);
        BigDecimal gross = s.getUnusedLeaveGross();
        assertThat(gross).isEqualByComparingTo("20000.00"); // 60.000 / 30 × 10
        BigDecimal base = rates.ceiling().signum() > 0 ? gross.min(rates.ceiling()) : gross;
        assertThat(s.getUnusedLeaveSgkEmployee()).isEqualByComparingTo(pct(base, rates.employee()));
        assertThat(s.getUnusedLeaveUnemploymentEmployee()).isEqualByComparingTo(pct(base, rates.unemploymentEmployee()));
        assertThat(s.getUnusedLeaveSgkEmployer()).isEqualByComparingTo(pct(base, rates.employer()));
        assertThat(s.getUnusedLeaveSgkEmployee()).isPositive();

        BigDecimal net = gross.subtract(s.getUnusedLeaveSgkEmployee()).subtract(s.getUnusedLeaveUnemploymentEmployee())
                .subtract(s.getUnusedLeaveIncomeTax()).subtract(s.getUnusedLeaveStampTax());
        assertThat(s.getUnusedLeaveNet()).isEqualByComparingTo(net);
        // GV matrahı SGK düşülmüş tutar: aynı dilimde brüt üstünden hesaplanandan küçük
        String brackets = payrollService.incomeTaxBrackets(COMPANY, EXIT);
        BigDecimal cumBefore = s.getCumulativeTaxBaseBefore().add(s.getNoticeGross());
        BigDecimal taxOnGross = LegalPayrollEngine.progressiveIncomeTax(cumBefore.add(gross), brackets)
                .subtract(LegalPayrollEngine.progressiveIncomeTax(cumBefore, brackets));
        assertThat(s.getUnusedLeaveIncomeTax()).isLessThan(taxOnGross);
    }

    @Test
    void exitMonthPayrollThatUsedTheWholeCeiling_leavesNoSgkForLeavePay() {
        PayrollService.SgkRates rates = payrollService.sgkRates(COMPANY, EXIT);
        org.junit.jupiter.api.Assumptions.assumeTrue(rates.ceiling().signum() > 0, "SGK tavanı tanımlı değil");
        Employee e = employee();
        PayrollPeriod p = payrollPeriodRepository
                .findByCompanyIdAndPeriodYearAndPeriodMonth(COMPANY, EXIT.getYear(), EXIT.getMonthValue())
                .orElseGet(() -> {
                    PayrollPeriod np = new PayrollPeriod();
                    np.setCompanyId(COMPANY);
                    np.setPeriodYear(EXIT.getYear());
                    np.setPeriodMonth(EXIT.getMonthValue());
                    np.setStatus(PayrollPeriodStatus.DRAFT);
                    np.setCreatedAt(LocalDateTime.now());
                    return payrollPeriodRepository.saveAndFlush(np);
                });
        PayrollLine line = new PayrollLine();
        line.setPayrollPeriodId(p.getId());
        line.setEmployeeId(e.getId());
        line.setSgkEmployee(pct(rates.ceiling(), rates.employee())); // çıkış ayı bordrosu tavanın tamamını kullanmış
        payrollLineRepository.saveAndFlush(line);

        SeveranceCalculation s = calc(e, 10);

        assertThat(s.getUnusedLeaveSgkEmployee()).isEqualByComparingTo("0");
        assertThat(s.getUnusedLeaveSgkEmployer()).isEqualByComparingTo("0");
    }

    @Test
    void posting_includesEmployeeAndEmployerSgk_andEveryEntryIsBalanced() {
        Employee e = employee();
        SeveranceCalculation s = calc(e, 10);
        severanceService.post(COMPANY, 1L, s.getId());

        List<JournalEntry> entries = journalEntryRepository.findAll().stream()
                .filter(j -> COMPANY.equals(j.getCompanyId()) && j.getSourceEvent() == PostingEventType.SEVERANCE_POSTED
                        && s.getId().equals(j.getSourceDocumentId()))
                .toList();
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (JournalEntry j : entries) {
            BigDecimal d = j.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal c = j.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(d).isEqualByComparingTo(c);
            debit = debit.add(d);
            credit = credit.add(c);
        }
        BigDecimal totalGross = s.getSeveranceGross().add(s.getNoticeGross()).add(s.getUnusedLeaveGross());
        BigDecimal employer = s.getUnusedLeaveSgkEmployer().add(s.getUnusedLeaveUnemploymentEmployer());
        // gider = tüm brütler + izin ücretinin işveren SGK/işsizlik payı
        assertThat(debit).isEqualByComparingTo(totalGross.add(employer));
    }

    private SeveranceCalculation calc(Employee e, int leaveDays) {
        return severanceService.calculate(COMPANY, 1L, new SeveranceService.Request(
                e.getId(), EXIT, "ISVEREN_FESIH", null, true, true, leaveDays));
    }

    private Employee employee() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("IK06-" + (System.nanoTime() % 1_000_000));
        e.setFullName("IK06 Izin SGK " + System.nanoTime());
        e.setEmploymentType("TAM_ZAMANLI");
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("60000.00"));
        e.setBaseNetSalary(BigDecimal.ZERO);
        e.setBesStatus("HARIC");
        e.setStatus(EmployeeStatus.ACTIVE);
        e.setHireDate(LocalDate.of(2036, 1, 1));
        return employeeRepository.saveAndFlush(e);
    }

    private static BigDecimal pct(BigDecimal amount, BigDecimal rate) {
        return amount.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }
}
