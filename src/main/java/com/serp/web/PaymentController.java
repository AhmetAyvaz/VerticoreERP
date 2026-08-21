package com.serp.web;

import com.serp.domain.common.PartyType;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.web.dto.PaymentDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris) ve SS4.3 (Finans Hareketleri), SS0.1/SS1/SS4/SS13. */
@RestController
@RequestMapping("/api/finance/payments")
public class PaymentController {

    private static final String SCREEN_KEY = "finance.transactions.form";

    private final PaymentRepository paymentRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;

    public PaymentController(
            PaymentRepository paymentRepository,
            CashBankAccountRepository cashBankAccountRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository) {
        this.paymentRepository = paymentRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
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
        fieldDefinitionValidationService.validateCreate(
                companyId,
                SCREEN_KEY,
                Map.of(
                        "payment_type", request.getPaymentType() == null ? "" : request.getPaymentType(),
                        "party_type", request.getPartyType() == null ? "" : request.getPartyType(),
                        "party_id", request.getPartyId() == null ? "" : request.getPartyId(),
                        "cash_bank_account_id", request.getCashBankAccountId() == null ? "" : request.getCashBankAccountId(),
                        "tutar", request.getAmount() == null ? "" : request.getAmount(),
                        "payment_date", request.getPaymentDate() == null ? "" : request.getPaymentDate(),
                        "payment_method", request.getPaymentMethod() == null ? "" : request.getPaymentMethod()));

        Payment payment = new Payment();
        payment.setCompanyId(companyId);
        payment.setPaymentType(FinancePaymentType.valueOf(request.getPaymentType()));
        payment.setPaymentMethod(request.getPaymentMethod());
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

        // bkz. PROGRESS.md madde 39 - Musteri/Tedarikci cari bakiyesi fatura ONAYINDA
        // ARTIRILIYOR (bkz. SalesInvoiceService/PurchaseInvoiceService); bu odemenin
        // (Tahsilat/Odeme) KARSILIGI olarak burada DUSURULMEZSE bakiye hicbir zaman geri
        // inmez - "InvoiceListPage > Tahsilat Ekle" / "PurchaseInvoiceListPage > Odeme
        // Ekle" akislarinin dogru calismasi icin gereklidir.
        if (payment.getPartyId() != null) {
            if (payment.getPartyType() == PartyType.CUSTOMER) {
                customerRepository.findById(payment.getPartyId()).ifPresent(customer -> {
                    customer.setBalance(nz(customer.getBalance()).subtract(payment.getAmount()));
                    customerRepository.save(customer);
                });
            } else if (payment.getPartyType() == PartyType.SUPPLIER) {
                supplierRepository.findById(payment.getPartyId()).ifPresent(supplier -> {
                    supplier.setBalance(nz(supplier.getBalance()).subtract(payment.getAmount()));
                    supplierRepository.save(supplier);
                });
            }
        }
        return toDto(saved);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private PaymentDto toDto(Payment payment) {
        PaymentDto dto = new PaymentDto();
        dto.setId(payment.getId());
        dto.setPaymentType(payment.getPaymentType() == null ? null : payment.getPaymentType().name());
        dto.setPaymentMethod(payment.getPaymentMethod());
        dto.setPartyType(payment.getPartyType() == null ? null : payment.getPartyType().name());
        dto.setPartyId(payment.getPartyId());
        dto.setCashBankAccountId(payment.getCashBankAccountId());
        dto.setAmount(payment.getAmount());
        dto.setPaymentDate(payment.getPaymentDate());
        dto.setMatchedInvoiceId(payment.getMatchedInvoiceId());
        return dto;
    }
}
