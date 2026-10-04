package com.serp.web;

import com.serp.domain.finance.PaymentTerm;
import com.serp.repository.PaymentTermRepository;
import com.serp.security.CurrentUser;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.PaymentPlanService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-FIYAT-008/009]) - Ödeme Koşulları tanımı + erken ödeme iskontosu /
 * geciken ödeme vade farkı hesaplama. */
@RestController
@RequestMapping("/api/settings/payment-terms")
public class PaymentTermController {

    private final PaymentTermRepository repository;
    private final PaymentPlanService planService;

    public PaymentTermController(PaymentTermRepository repository, PaymentPlanService planService) {
        this.repository = repository;
        this.planService = planService;
    }

    /** bkz. Faz S / S1b - çok satırlı ödeme planı satırları (kaydet = tam liste). */
    @GetMapping("/{id}/lines")
    public List<PaymentPlanService.LineDto> lines(@PathVariable Long id) {
        return planService.lines(CurrentUser.get().companyId(), id);
    }

    @PutMapping("/{id}/lines")
    public List<PaymentPlanService.LineDto> saveLines(@PathVariable Long id, @RequestBody List<PaymentPlanService.LineDto> body) {
        return planService.saveLines(CurrentUser.get().companyId(), id, body);
    }

    /** Fatura tarihi + tutar için taksit takvimi (satırı olmayan koşul = tek vade). */
    @GetMapping("/{id}/schedule")
    public List<PaymentPlanService.InstallmentDto> schedule(@PathVariable Long id, @RequestParam LocalDate invoiceDate, @RequestParam BigDecimal amount) {
        return planService.schedule(CurrentUser.get().companyId(), id, invoiceDate, amount);
    }

    @GetMapping
    public List<PaymentTerm> list() {
        return repository.findByCompanyIdOrderByCodeAsc(CurrentUser.get().companyId());
    }

    @PostMapping
    @Transactional
    public PaymentTerm save(@RequestBody PaymentTerm body) {
        Long companyId = CurrentUser.get().companyId();
        if (body.getId() == null && repository.existsByCompanyIdAndCode(companyId, body.getCode())) {
            throw new BusinessRuleViolationException("Bu ödeme koşulu kodu zaten var: " + body.getCode());
        }
        body.setCompanyId(companyId);
        return repository.save(body);
    }

    /** Belirli bir ödeme koşulu ve fatura/ödeme tarihi için erken ödeme iskontosu ya da vade farkı. */
    @GetMapping("/{id}/adjustment")
    public Map<String, Object> adjustment(@PathVariable Long id,
            @RequestParam String invoiceDate, @RequestParam String paymentDate, @RequestParam BigDecimal amount) {
        PaymentTerm t = repository.findById(id)
                .filter(x -> CurrentUser.get().companyId().equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Ödeme koşulu bulunamadı"));
        LocalDate inv = LocalDate.parse(invoiceDate);
        LocalDate pay = LocalDate.parse(paymentDate);
        long daysElapsed = ChronoUnit.DAYS.between(inv, pay);
        LocalDate dueDate = inv.plusDays(t.getTermDays());

        BigDecimal promptDiscount = BigDecimal.ZERO;
        BigDecimal lateInterest = BigDecimal.ZERO;
        String outcome;
        if (daysElapsed <= 0 || (t.getPromptDiscountPct().signum() > 0 && !pay.isAfter(inv))) {
            promptDiscount = amount.multiply(t.getPromptDiscountPct()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            outcome = "PROMPT_DISCOUNT";
        } else if (pay.isAfter(dueDate) && t.getLateInterestMonthlyPct().signum() > 0) {
            long lateDays = ChronoUnit.DAYS.between(dueDate, pay);
            lateInterest = amount.multiply(t.getLateInterestMonthlyPct())
                    .multiply(BigDecimal.valueOf(lateDays))
                    .divide(BigDecimal.valueOf(3000), 2, RoundingMode.HALF_UP); // aylık% × gün / 30 / 100
            outcome = "LATE_INTEREST";
        } else {
            outcome = "ON_TIME";
        }
        return Map.of(
                "outcome", outcome,
                "dueDate", dueDate,
                "promptDiscount", promptDiscount,
                "lateInterest", lateInterest,
                "adjustedAmount", amount.subtract(promptDiscount).add(lateInterest));
    }
}
