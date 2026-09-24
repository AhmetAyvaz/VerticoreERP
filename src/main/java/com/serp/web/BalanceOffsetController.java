package com.serp.web;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.engine.PostingContext;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.AccountMappingResolverService;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.InvoicePaymentStatusService;
import com.serp.service.JournalPostingService;
import com.serp.service.NumeratorService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 114 (System Refactoring) bölüm 3 - "Cari Bakiyeden Fatura Kapama &
 * Otomatik Mahsup Fişi Mekanizması".
 *
 * <p>Firmanın önceden fazla tahsilat/ödeme aldığı (içeride bakiyesi/alacağı olan) bir carinin
 * bir faturası, NAKİT AKIŞI OLMADAN, carinin içerideki fazla bakiyesinden mahsup edilir.
 * Frontend "Tahsilat Ekle" aksiyonunda cari alacaklıysa bir Modal ("Bakiyeden Öde / Manuel
 * Tahsilat") gösterir; "Bakiyeden Öde (Mahsup Et)" bu uca gelir.
 *
 * <ul>
 *   <li>Banka/kasa DEĞİŞMEZ.</li>
 *   <li>Yevmiye kaydı HARD-CODED DEĞİL - {@link PostingEventType#CUSTOMER_BALANCE_OFFSET}
 *       tetikleyicisiyle kural motoru (posting_rules) devreye girer. Örnek fiş (328,90 TL):
 *       120.01 BORÇ 328,90 (eski avans/alacağı kapama) + 120.01 ALACAK 328,90 (yeni fatura
 *       borcunu kapama). 100/102 hesabı yer almadığından Fiş Tipi = MAHSUP.</li>
 *   <li>Uygun aktif kural yoksa işlem TÜMDEN REDDEDİLİR (mahsup, muhasebe kaydı olmadan
 *       anlamsızdır - bkz. bölüm 4.3'ün Tahsilat/Ödeme'den farklı ele alınışı).</li>
 *   <li>Fatura tutarı carinin 120/320 alt defterinde zaten fatura onayında borç yazıldığından
 *       ve avans da alacak yazıldığından, bu MAHSUP fişi 120/120 wash'tır - {@code
 *       customers.balance} DEĞİŞMEZ; yalnızca fatura AÇIK/KAPALI statüsü ve izlenebilirlik
 *       (hangi avans hangi faturayı kapattı) sağlanır.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/finance/balance-offset")
public class BalanceOffsetController {

    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final PaymentRepository paymentRepository;
    private final JournalPostingService journalPostingService;
    private final InvoicePaymentStatusService invoicePaymentStatusService;
    private final NumeratorService numeratorService;
    private final AccountMappingResolverService accountMappingResolverService;

    public BalanceOffsetController(
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            PaymentRepository paymentRepository,
            JournalPostingService journalPostingService,
            InvoicePaymentStatusService invoicePaymentStatusService,
            NumeratorService numeratorService,
            AccountMappingResolverService accountMappingResolverService) {
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.paymentRepository = paymentRepository;
        this.journalPostingService = journalPostingService;
        this.invoicePaymentStatusService = invoicePaymentStatusService;
        this.numeratorService = numeratorService;
        this.accountMappingResolverService = accountMappingResolverService;
    }

    public record OffsetRequest(String partyType, Long partyId, Long invoiceId, BigDecimal amount) {}

    public record OffsetResponse(
            Long paymentId, String paymentNumber, Long journalEntryId, String invoicePaymentStatus, BigDecimal offsetAmount) {}

    /** bkz. sınıf yorumu - "Bakiyeden Öde (Mahsup Et)". */
    @PostMapping
    @Transactional
    public OffsetResponse offset(@RequestBody OffsetRequest request) {
        var user = CurrentUser.get();
        Long companyId = user.companyId();

        PartyType partyType = PartyType.valueOf(request.partyType());
        if (request.partyId() == null || request.invoiceId() == null) {
            throw new BusinessRuleViolationException("Cari ve fatura seçilmelidir.");
        }
        BigDecimal amount = request.amount() == null ? BigDecimal.ZERO : request.amount();
        if (amount.signum() <= 0) {
            throw new BusinessRuleViolationException("Mahsup tutarı sıfırdan büyük olmalıdır.");
        }

        // ----- Fatura + kalan bakiye doğrulama -----
        String invoiceNumber;
        BigDecimal remaining;
        LocalDate entryDate = LocalDate.now();
        if (partyType == PartyType.CUSTOMER) {
            var invoice = invoiceRepository
                    .findById(request.invoiceId())
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Fatura bulunamadı: id=" + request.invoiceId()));
            if (invoice.getStatus() != DocumentStatus.APPROVED) {
                throw new BusinessRuleViolationException("Yalnızca onaylanmış faturalar mahsup edilebilir.");
            }
            if (!request.partyId().equals(invoice.getCustomerId())) {
                throw new BusinessRuleViolationException("Fatura seçilen cariye ait değil.");
            }
            invoiceNumber = invoice.getInvoiceNumber();
            remaining = nz(invoice.getRemainingBalance());
        } else {
            var invoice = purchaseInvoiceRepository
                    .findById(request.invoiceId())
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .filter(i -> companyId.equals(i.getCompanyId()))
                    .orElseThrow(() -> new BusinessRuleViolationException("Fatura bulunamadı: id=" + request.invoiceId()));
            if (invoice.getStatus() != DocumentStatus.APPROVED) {
                throw new BusinessRuleViolationException("Yalnızca onaylanmış faturalar mahsup edilebilir.");
            }
            if (!request.partyId().equals(invoice.getSupplierId())) {
                throw new BusinessRuleViolationException("Fatura seçilen cariye ait değil.");
            }
            invoiceNumber = invoice.getInvoiceNumber();
            remaining = nz(invoice.getRemainingBalance());
        }
        if (remaining.signum() <= 0) {
            throw new BusinessRuleViolationException("Fatura zaten kapalı - mahsup edilecek bakiye yok.");
        }

        // ----- Carinin kullanılabilir fazla bakiyesi -----
        BigDecimal availableCredit = availableCredit(partyType, request.partyId());
        if (availableCredit.signum() <= 0) {
            throw new BusinessRuleViolationException(
                    "Carinin mahsup edilebilecek fazla bakiyesi (içeride alacağı) yok.");
        }
        BigDecimal maxOffset = remaining.min(availableCredit);
        if (amount.compareTo(maxOffset) > 0) {
            throw new BusinessRuleViolationException(
                    "Mahsup tutarı, fatura kalan bakiyesi (" + remaining + ") ve carinin kullanılabilir bakiyesi ("
                            + availableCredit + ") minimumunu aşamaz.");
        }

        // ----- Mahsup Payment kaydı (nakit akışı YOK) -----
        Payment payment = new Payment();
        payment.setCompanyId(companyId);
        payment.setPaymentNumber(generatePaymentNumber(companyId));
        payment.setPaymentType(partyType == PartyType.CUSTOMER ? FinancePaymentType.TAHSILAT : FinancePaymentType.ODEME);
        payment.setPaymentMethod("MAHSUP");
        payment.setPartyType(partyType);
        payment.setPartyId(request.partyId());
        payment.setCashBankAccountId(null);
        payment.setAmount(amount);
        payment.setPartyAppliedAmount(amount);
        payment.setPaymentDate(entryDate);
        payment.setMatchedInvoiceId(request.invoiceId());
        payment.setIsBalanceOffset(true);
        payment.setCreatedBy(user.userId());
        payment.setCreatedAt(LocalDateTime.now());
        payment.setStatus("ACTIVE");
        Payment saved = paymentRepository.save(payment);

        // ----- Otomatik MAHSUP Fişi (kural motoru - hard-coded DEĞİL) -----
        Map<String, Object> extra = new HashMap<>();
        // bkz. PaymentController.buildPaymentPostingContext AYNI yorum - "Hesap Eşleştirme
        // Kuralları" Faz 3 (PARTY_ACCOUNT düzeltmesi).
        extra.put("party_account_code", accountMappingResolverService.resolveOverride(
                companyId, partyType, request.partyId(), partyType == PartyType.CUSTOMER ? "120.01" : "320.01"));
        extra.put("offset_amount", amount);
        PostingContext context = PostingContext.builder()
                .companyId(companyId)
                .eventType(PostingEventType.CUSTOMER_BALANCE_OFFSET)
                .sourceDocumentId(request.invoiceId())
                .entryDate(entryDate)
                .createdBy(user.userId())
                .description("Cari Bakiye Mahsubu - Fatura " + invoiceNumber)
                .partyType(partyType)
                .partyId(request.partyId())
                .extraFields(extra)
                .build();

        Optional<JournalEntry> entryOpt = journalPostingService.postOrWarn(context);
        if (entryOpt.isEmpty()) {
            // bkz. sınıf yorumu - mahsup, muhasebe kaydı olmadan anlamsız => işlemi tümden reddet
            // (@Transactional rollback - Payment kaydı da geri alınır).
            throw new BusinessRuleViolationException(
                    "Cari Bakiye Mahsubu için yevmiye kaydı oluşturulamadı - tanımlı bir kayıt şablonu yok. "
                            + "Mahsup işlemi yapılamadı, sistem yöneticinizle görüşün.");
        }
        saved.setJournalEntryId(entryOpt.get().getId());
        saved = paymentRepository.save(saved);

        // ----- Fatura AÇIK/KAPALI statüsünü yeniden hesapla (mahsup kaydı matchedInvoiceId taşır) -----
        if (partyType == PartyType.CUSTOMER) {
            invoicePaymentStatusService.recomputeForCustomer(companyId, request.partyId());
        } else {
            invoicePaymentStatusService.recomputeForSupplier(companyId, request.partyId());
        }

        String newStatus = partyType == PartyType.CUSTOMER
                ? invoiceRepository.findById(request.invoiceId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(i -> i.getPaymentStatus()).orElse(null)
                : purchaseInvoiceRepository.findById(request.invoiceId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).map(i -> i.getPaymentStatus()).orElse(null);

        return new OffsetResponse(saved.getId(), saved.getPaymentNumber(), saved.getJournalEntryId(), newStatus, amount);
    }

    /** Carinin içeride alacağı (kullanılabilir fazla bakiye). Bu projede hem müşteri hem
     * tedarikçide {@code balance > 0} "cari bize borçlu", {@code balance < 0} "biz cariye
     * borçluyuz / cari fazla ödeme aldı" demektir (bkz. PaymentController#applyPartyBalanceDelta,
     * SalesInvoiceService/PurchaseInvoiceService onay bakiye artışı) - dolayısıyla ikisinde de
     * kullanılabilir fazla bakiye = {@code -balance} (pozitifse). */
    private BigDecimal availableCredit(PartyType partyType, Long partyId) {
        BigDecimal balance = partyType == PartyType.CUSTOMER
                ? customerRepository.findById(partyId).map(c -> nz(c.getBalance())).orElse(BigDecimal.ZERO)
                : supplierRepository.findById(partyId).map(s -> nz(s.getBalance())).orElse(BigDecimal.ZERO);
        BigDecimal credit = balance.negate();
        return credit.signum() > 0 ? credit : BigDecimal.ZERO;
    }

    private String generatePaymentNumber(Long companyId) {
        try {
            return numeratorService.generate(companyId, NumeratorObjectType.PAYMENT, null);
        } catch (IllegalStateException ex) {
            return null;
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
