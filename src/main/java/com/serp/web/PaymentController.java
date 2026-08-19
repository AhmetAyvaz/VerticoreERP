package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.PaymentRepository;
import com.serp.security.CurrentUser;
import com.serp.web.dto.PaymentDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris) ve SS4.3 (Finans Hareketleri). */
@RestController
@RequestMapping("/api/finance/payments")
public class PaymentController {

    private final PaymentRepository paymentRepository;
    private final CashBankAccountRepository cashBankAccountRepository;

    public PaymentController(PaymentRepository paymentRepository, CashBankAccountRepository cashBankAccountRepository) {
        this.paymentRepository = paymentRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
    }

    @GetMapping
    public List<PaymentDto> list() {
        Long companyId = CurrentUser.get().companyId();
        return paymentRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()))
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    @Transactional
    public PaymentDto create(@RequestBody PaymentDto request) {
        Long companyId = CurrentUser.get().companyId();
        Payment payment = new Payment();
        payment.setCompanyId(companyId);
        payment.setPaymentType(FinancePaymentType.valueOf(request.getPaymentType()));
        payment.setPartyType(PartyType.valueOf(request.getPartyType()));
        payment.setPartyId(request.getPartyId());
        payment.setCashBankAccountId(request.getCashBankAccountId());
        payment.setAmount(request.getAmount());
        payment.setPaymentDate(request.getPaymentDate());
        payment.setMatchedInvoiceId(request.getMatchedInvoiceId());
        payment.setCreatedBy(CurrentUser.get().userId());
        payment.setCreatedAt(LocalDateTime.now());
        Payment saved = paymentRepository.save(payment);

        if (request.getCashBankAccountId() != null) {
            cashBankAccountRepository.findById(request.getCashBankAccountId()).ifPresent(account -> {
                BigDecimal delta = payment.getPaymentType() == FinancePaymentType.TAHSILAT
                        ? payment.getAmount()
                        : payment.getAmount().negate();
                account.setCurrentBalance(account.getCurrentBalance().add(delta));
                cashBankAccountRepository.save(account);
            });
        }
        return toDto(saved);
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
