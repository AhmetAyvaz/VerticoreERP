package com.serp.web;

import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.CheckDirection;
import com.serp.domain.finance.CheckNote;
import com.serp.domain.finance.CheckStatus;
import com.serp.domain.finance.Payment;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CheckNoteRepository;
import com.serp.repository.PaymentRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PaymentDto;
import com.serp.web.dto.report.CashFlowRowDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. serp-spec.md SS4.4 (Finans Raporlari: Gunluk Kasa, Banka Hesap
 * Ekstreleri, Nakit Akis Projeksiyonu).
 *
 * Basitlestirme notu: Nakit akis projeksiyonu burada yalnizca portfoydeki
 * cek/senetlerin vade tarihlerinden hesaplanir; acik faturalarin vade
 * tarihleri (henuz tahsilat/odeme ile eslestirilmemis olanlar) Faz 1
 * kapsaminda projeksiyona dahil edilmemistir.
 */
@RestController
@RequestMapping("/api/finance/reports")
public class FinanceReportController {

    private final PaymentRepository paymentRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final CheckNoteRepository checkNoteRepository;

    public FinanceReportController(
            PaymentRepository paymentRepository,
            CashBankAccountRepository cashBankAccountRepository,
            CheckNoteRepository checkNoteRepository) {
        this.paymentRepository = paymentRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.checkNoteRepository = checkNoteRepository;
    }

    @GetMapping("/daily-cash")
    public List<PaymentDto> dailyCash(@RequestParam(required = false) LocalDate date) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate target = date == null ? LocalDate.now() : date;
        Map<Long, CashBankAccount> kasaAccounts = cashBankAccountRepository.findAll().stream()
                .filter(a -> companyId.equals(a.getCompanyId()) && "KASA".equals(a.getAccountType().name()))
                .collect(java.util.stream.Collectors.toMap(CashBankAccount::getId, a -> a));
        return paymentRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()))
                .filter(p -> target.equals(p.getPaymentDate()))
                .filter(p -> p.getCashBankAccountId() != null && kasaAccounts.containsKey(p.getCashBankAccountId()))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/account-statement")
    public List<PaymentDto> accountStatement(@RequestParam Long accountId) {
        Long companyId = CurrentUser.get().companyId();
        return paymentRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()) && accountId.equals(p.getCashBankAccountId()))
                .sorted(Comparator.comparing(Payment::getPaymentDate))
                .map(this::toDto)
                .toList();
    }

    @GetMapping("/cash-flow-projection")
    public List<CashFlowRowDto> cashFlowProjection(@RequestParam(defaultValue = "30") int days) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate today = LocalDate.now();
        LocalDate horizon = today.plusDays(days);
        List<CheckNote> upcoming =
                checkNoteRepository.findByCompanyIdAndStatusAndDueDateBetween(companyId, CheckStatus.PORTFOYDE, today, horizon);

        Map<LocalDate, CashFlowRowDto> byDate = new TreeMap<>();
        for (CheckNote check : upcoming) {
            CashFlowRowDto row =
                    byDate.computeIfAbsent(check.getDueDate(), d -> new CashFlowRowDto(d, BigDecimal.ZERO, BigDecimal.ZERO));
            if (check.getDirection() == CheckDirection.ALINAN) {
                row.setExpectedInflow(row.getExpectedInflow().add(check.getAmount()));
            } else {
                row.setExpectedOutflow(row.getExpectedOutflow().add(check.getAmount()));
            }
        }
        return List.copyOf(byDate.values());
    }

    private PaymentDto toDto(Payment payment) {
        PaymentDto dto = new PaymentDto();
        dto.setId(payment.getId());
        dto.setPaymentType(payment.getPaymentType() == null ? null : payment.getPaymentType().name());
        dto.setPartyType(payment.getPartyType() == null ? null : payment.getPartyType().name());
        dto.setPartyId(payment.getPartyId());
        dto.setCashBankAccountId(payment.getCashBankAccountId());
        dto.setAmount(payment.getAmount());
        dto.setPaymentDate(payment.getPaymentDate());
        dto.setMatchedInvoiceId(payment.getMatchedInvoiceId());
        return dto;
    }
}
