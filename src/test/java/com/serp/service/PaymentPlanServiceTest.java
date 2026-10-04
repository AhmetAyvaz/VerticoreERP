package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.finance.PaymentTerm;
import com.serp.repository.PaymentTermRepository;
import com.serp.service.PaymentPlanService.InstallmentDto;
import com.serp.service.PaymentPlanService.LineDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1b - çok satırlı ödeme planı: doğrulama ve taksit takvimi. */
@SpringBootTest
@Transactional
class PaymentPlanServiceTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate INVOICE = LocalDate.of(2026, 1, 15);

    @Autowired PaymentPlanService service;
    @Autowired PaymentTermRepository terms;

    private Long term(Long companyId, int termDays) {
        PaymentTerm t = new PaymentTerm();
        t.setCompanyId(companyId);
        t.setCode("S1B-" + System.nanoTime());
        t.setName("Plan testi");
        t.setTermDays(termDays);
        return terms.save(t).getId();
    }

    private static LineDto pct(String v, int days) {
        return new LineDto("PERCENT", new BigDecimal(v), "DAYS", days);
    }

    @Test
    void noLines_isSingleInstallmentFromTermDays() {
        Long id = term(COMPANY, 30);
        List<InstallmentDto> s = service.schedule(COMPANY, id, INVOICE, new BigDecimal("1000"));
        assertThat(s).containsExactly(new InstallmentDto(1, LocalDate.of(2026, 2, 14), new BigDecimal("1000.00")));
    }

    @Test
    void percentFixedRemainder_sumsExactlyToTotal_andMonthEndWorks() {
        Long id = term(COMPANY, 0);
        service.saveLines(COMPANY, id, List.of(
                pct("30", 0),
                new LineDto("FIXED", new BigDecimal("100.00"), "DAYS", 15),
                new LineDto("REMAINDER", null, "MONTH_END", 30)));

        List<InstallmentDto> s = service.schedule(COMPANY, id, INVOICE, new BigDecimal("1000.01"));

        assertThat(s).extracting(InstallmentDto::dueDate)
                .containsExactly(INVOICE, INVOICE.plusDays(15), LocalDate.of(2026, 1, 31).plusDays(30));
        assertThat(s.get(0).amount()).isEqualByComparingTo("300.00");
        assertThat(s.get(1).amount()).isEqualByComparingTo("100.00");
        assertThat(s.stream().map(InstallmentDto::amount).reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("1000.01");
    }

    @Test
    void percentOnly_lastLineAbsorbsRounding() {
        Long id = term(COMPANY, 0);
        service.saveLines(COMPANY, id, List.of(pct("33.33", 0), pct("33.33", 30), pct("33.34", 60)));

        List<InstallmentDto> s = service.schedule(COMPANY, id, INVOICE, new BigDecimal("100.00"));

        assertThat(s.stream().map(InstallmentDto::amount).reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("100.00");
    }

    @Test
    void saveLines_replacesAndRejectsInvalidPlans() {
        Long id = term(COMPANY, 0);
        service.saveLines(COMPANY, id, List.of(pct("50", 0), pct("50", 30)));
        service.saveLines(COMPANY, id, List.of(pct("100", 10)));
        assertThat(service.lines(COMPANY, id)).hasSize(1);

        assertThatThrownBy(() -> service.saveLines(COMPANY, id, List.of(pct("60", 0), pct("50", 30))))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("%100");
        assertThatThrownBy(() -> service.saveLines(COMPANY, id, List.of(pct("40", 0))))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Kalan");
        assertThatThrownBy(() -> service.saveLines(COMPANY, id, List.of(
                new LineDto("REMAINDER", null, "DAYS", 0), pct("10", 5)))).hasMessageContaining("son satır");
        assertThatThrownBy(() -> service.saveLines(COMPANY, id, List.of(new LineDto("BOGUS", null, "DAYS", 0))))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.saveLines(COMPANY, id, List.of(new LineDto("PERCENT", new BigDecimal("100"), "DAYS", -1))))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.saveLines(COMPANY, id, List.of(pct("33.333", 0)))).hasMessageContaining("ondalık");
        assertThat(service.lines(COMPANY, id)).hasSize(1); // hatalı kayıtlar mevcut planı bozmaz
        service.saveLines(COMPANY, id, List.of());
        assertThat(service.lines(COMPANY, id)).isEmpty();
    }

    @Test
    void fixedExceedingTotal_isRejectedAtSchedule() {
        Long id = term(COMPANY, 0);
        service.saveLines(COMPANY, id, List.of(new LineDto("FIXED", new BigDecimal("900"), "DAYS", 0),
                new LineDto("REMAINDER", null, "DAYS", 30)));
        assertThatThrownBy(() -> service.schedule(COMPANY, id, INVOICE, new BigDecimal("500")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("aşıyor");
    }

    @Test
    void otherCompanyTerm_isInvisible() {
        Long foreign = term(666L, 0);
        assertThatThrownBy(() -> service.lines(COMPANY, foreign)).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.saveLines(COMPANY, foreign, List.of())).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.schedule(COMPANY, foreign, INVOICE, BigDecimal.TEN))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
