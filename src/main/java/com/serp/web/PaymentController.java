package com.serp.web;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.engine.PostingContext;
import com.serp.engine.VatRateAccountRouter;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.AccountMappingResolverService;
import com.serp.service.AuditLogService;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.CashTevsikPolicy;
import com.serp.service.ExchangeRateService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.FinanceJournalPostingService;
import com.serp.service.FinanceJournalPostingService.Line;
import com.serp.service.InvoicePaymentStatusService;
import com.serp.service.JournalPostingService;
import com.serp.service.DocumentNumberGenerator;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.PaymentDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. serp-spec.md SS4.2 (Tahsilat/Odeme Giris) ve SS4.3 (Finans Hareketleri), SS0.1/SS1/SS4/SS13.
 *
 * <p>bkz. "SERP Finans, Kasa/Banka, POS ve Tahsilat/Odeme Modulu..." master prompt - TAM
 * yeniden yazildi. Yeni sorumluluklar: (a) Odeme Yontemi'ne (NAKIT/HAVALE_EFT/KREDI_KARTI)
 * gore ANLIK, sunucu-tarafi hesaplanan komisyon/masraf kirilimlarinin dogrulanmasi (istemci
 * NET tutari GONDEREMEZ - bkz. {@link #computeAmounts} "Strict Math Guard"), (b) Kasa
 * Yetersiz Bakiye Guard'i (yalnizca NAKIT+ODEME icin - bkz. bolum 5), (c) 2/3/4 satirli
 * dengeli Yevmiye Fisi'nin {@link FinanceJournalPostingService} ile otomatik uretilmesi,
 * (d) Idempotency-Key destegi (bolum 6), (e) Iptal/Ters Kayit (bolum 5 "Istisna Guard").
 */
@RestController
@RequestMapping("/api/finance/payments")
public class PaymentController {

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.MasterDataLinkResolver masterDataLinkResolver;

    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.AccountRoleService accountRoleService;

    private static final String SCREEN_KEY = "finance.transactions.form";

    private final PaymentRepository paymentRepository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final FinanceJournalPostingService financeJournalPostingService;
    private final AuditLogService auditLogService;
    private final InvoicePaymentStatusService invoicePaymentStatusService;
    private final SystemParameterService systemParameterService;
    private final InvoiceRepository invoiceRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final ExchangeRateService exchangeRateService;
    private final JournalPostingService journalPostingService;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final com.serp.service.AccountingPeriodLockService accountingPeriodLockService;
    private final AccountMappingResolverService accountMappingResolverService;
    private final VatRateAccountRouter vatRateAccountRouter;

    public PaymentController(
            PaymentRepository paymentRepository,
            CashBankAccountRepository cashBankAccountRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            JournalEntryRepository journalEntryRepository,
            FinanceJournalPostingService financeJournalPostingService,
            AuditLogService auditLogService,
            InvoicePaymentStatusService invoicePaymentStatusService,
            SystemParameterService systemParameterService,
            InvoiceRepository invoiceRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            ExchangeRateService exchangeRateService,
            JournalPostingService journalPostingService,
            DocumentNumberGenerator documentNumberGenerator,
            com.serp.service.AccountingPeriodLockService accountingPeriodLockService,
            AccountMappingResolverService accountMappingResolverService,
            VatRateAccountRouter vatRateAccountRouter) {
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.accountMappingResolverService = accountMappingResolverService;
        this.vatRateAccountRouter = vatRateAccountRouter;
        this.paymentRepository = paymentRepository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.financeJournalPostingService = financeJournalPostingService;
        this.auditLogService = auditLogService;
        this.invoicePaymentStatusService = invoicePaymentStatusService;
        this.systemParameterService = systemParameterService;
        this.invoiceRepository = invoiceRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.exchangeRateService = exchangeRateService;
        this.journalPostingService = journalPostingService;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    @GetMapping
    public List<PaymentDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        return paymentRepository.findByCompanyIdOrderByIdDesc(companyId).stream()
                .map(this::toDto)
                .toList();
    }

    @PostMapping
    @Transactional
    public PaymentDto create(@RequestBody PaymentDto request, @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        Long companyId = CurrentUser.get().companyId();

        // bkz. sinif yorumu (d) - ayni Idempotency-Key ile daha once basariyla olusturulmus
        // bir kayit varsa, YENI bir kayit ACILMAZ; mevcut kayit AYNEN geri donulur (agdaki
        // gecikme/timeout nedenli mukerrer POST'lar zararsiz hale gelir).
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<Payment> existing = paymentRepository.findByCompanyIdAndIdempotencyKey(companyId, idempotencyKey);
            if (existing.isPresent()) {
                return toDto(existing.get());
            }
        }

        if (request.getPaymentDate() != null) {
            accountingPeriodLockService.assertDocumentDate(companyId, request.getPaymentDate());
        }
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

        // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu (bölüm 2) - FIN_MATCH_INVOICE_MANDATORY
        // V6'dan beri seed edilmişti ama hiç okunmuyordu; matchedInvoiceId her zaman opsiyoneldi.
        if (systemParameterService.getBoolean(companyId, "FIN_MATCH_INVOICE_MANDATORY", false) && request.getMatchedInvoiceId() == null) {
            throw new BusinessRuleViolationException("Bu şirket ayarında tahsilat/ödeme kaydı bir faturaya eşleştirilmeden kaydedilemez.");
        }
        FinancePaymentType paymentType = FinancePaymentType.valueOf(request.getPaymentType());
        PartyType partyType = PartyType.valueOf(request.getPartyType());
        CashBankAccount account = request.getCashBankAccountId() == null
                ? null
                : cashBankAccountRepository
                        .findById(request.getCashBankAccountId())
                        .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                        .orElseThrow(() -> new BusinessRuleViolationException("Kasa/Banka/POS hesabı bulunamadı"));

        ComputedAmounts computed = computeAmounts(companyId, request, paymentType, account);

        // bkz. GOREV bolum 5 + PROGRESS madde 131 (test.md CODE-07) - "Kasa Yetersiz Bakiye
        // Guard'i" artık atomik KOŞULLU UPDATE ile aşağıda (payment + yevmiye ile aynı tx içinde)
        // uygulanır; yarış penceresi yoktur.

        // bkz. PROGRESS madde 114 bölüm 4 - "Yevmiye Otomasyonu TAM RIP-OUT": Tahsilat/Ödeme
        // fişi artık koda gömülü satırlardan (#buildLines) DEĞİL, posting_rules tablosundan
        // (FINANCE_PAYMENT_POSTED kuralları, bkz. V70) türetilir. İş kuralı hesabı
        // (komisyon/masraf kırılımı) yine SUNUCUDA yapılır (#computeAmounts) - yalnızca hesap
        // kodu ve satır EŞLEMESİ artık parametrik/DB tabanlıdır. Eşleşen aktif kural yoksa fiş
        // OLUŞTURULMAZ, kayıt yine kaydedilir ve kullanıcıya toast uyarısı döner (bölüm 4.3).
        // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - carinin blended TL
        // bakiyesi ve #applyKurFarkiToEntry HEP TL üzerinden çalışır; `computed.partyAmount`
        // dövizli bir hesaptan geliyorsa (currency != TRY) TL karşılığı burada üretilir.
        BigDecimal partyAmountForBalance = computed.toTl(computed.partyAmount);
        String warning = null;

        // bkz. PROGRESS madde 135 BÖLÜM E ([TC-VERGI-171]) - VUK 459 nakit tevsik zorunluluğu
        // (limit HER ZAMAN TL - bkz. Bölüm E, döviz hesap ise TL karşılığı kullanılır).
        {
            BigDecimal tevsikLimit = systemParameterService.getBigDecimal(companyId, "ACCT_CASH_TEVSIK_LIMIT", null);
            BigDecimal cashAmount = computed.toTl(computed.grossAmount != null ? computed.grossAmount : computed.partyAmount);
            String policy = systemParameterService.getString(companyId, "ACCT_CASH_TEVSIK_POLICY", "WARN_AND_ALLOW");
            CashTevsikPolicy.Outcome outcome =
                    CashTevsikPolicy.evaluate(request.getPaymentMethod(), cashAmount, tevsikLimit, policy);
            if (outcome == CashTevsikPolicy.Outcome.BLOCK) {
                throw new BusinessRuleViolationException(CashTevsikPolicy.message(tevsikLimit));
            }
            if (outcome == CashTevsikPolicy.Outcome.WARN) {
                warning = CashTevsikPolicy.message(tevsikLimit);
            }
        }

        Payment payment = new Payment();
        payment.setCompanyId(companyId);
        payment.setPaymentNumber(generatePaymentNumber(companyId));
        payment.setPaymentType(paymentType);
        var paymentMethodItem = masterDataLinkResolver.resolve(companyId, "PAYMENT_TYPE", request.getPaymentMethodId(), request.getPaymentMethod());
        payment.setPaymentMethod(paymentMethodItem != null ? com.serp.service.MasterDataLinkResolver.textOf(paymentMethodItem) : request.getPaymentMethod());
        payment.setPaymentMethodId(paymentMethodItem != null ? paymentMethodItem.getId() : null);
        payment.setPartyType(partyType);
        payment.setPartyId(request.getPartyId());
        payment.setCashBankAccountId(request.getCashBankAccountId());
        payment.setAmount(computed.partyAmount);
        payment.setGrossAmount(computed.grossAmount);
        payment.setCommissionAmount(computed.commissionAmount);
        payment.setCommissionVatAmount(computed.commissionVatAmount);
        payment.setBankFeeAmount(computed.bankFeeAmount);
        payment.setBankFeeVatAmount(computed.bankFeeVatAmount);
        payment.setBankFeeVatRate(computed.bankFeeVatRate);
        payment.setReferenceNo(request.getReferenceNo());
        payment.setCounterpartyIban(request.getCounterpartyIban());
        payment.setCurrency(computed.currency);
        payment.setExchangeRate(computed.exchangeRate);
        payment.setPaymentDate(request.getPaymentDate());
        payment.setMatchedInvoiceId(request.getMatchedInvoiceId());
        payment.setCreatedBy(CurrentUser.get().userId());
        payment.setCreatedAt(LocalDateTime.now());
        payment.setStatus("ACTIVE");
        payment.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
        Payment saved = paymentRepository.save(payment);

        // Hesap seçilmemiş (opsiyonel alan açıklıkta / Çek-Senet gibi ayrı ekrandan yönetilen
        // akış) - fiş KESİLMEZ, yalnızca cari hareket işlenir (mevcut #buildLines davranışı).
        if (account != null) {
            PostingContext context = buildPaymentPostingContext(
                    companyId, saved, paymentType, request.getPaymentMethod(), account, partyType, computed);
            Optional<JournalEntry> entryOpt = journalPostingService.postOrWarn(context);
            if (entryOpt.isEmpty()) {
                // Fişsiz kayıt kasa/cari alt defterini büyük defterden koparır; işlem geri alınır (@Transactional).
                throw new BusinessRuleViolationException("Bu ödeme/tahsilat tipi için tanımlı bir yevmiye kayıt şablonu bulunamadı - "
                        + "kayıt yapılamadı. Sistem yöneticinizle görüşün.");
            } else {
                JournalEntry entry = entryOpt.get();
                // bkz. AUDIT_REPORT.md bulgu 1.1 - "kur farkı" istisnası kural motorunun
                // ÜSTÜNE, post-resolution katmanı olarak uygulanır (değişken işaret/tutar bir
                // statik kural satırı ile ifade edilemez - bilinçli sınır).
                BigDecimal bookedTl = applyKurFarkiToEntry(companyId, entry, request.getMatchedInvoiceId(), partyType, partyAmountForBalance);
                if (bookedTl != null) {
                    partyAmountForBalance = bookedTl;
                    journalEntryRepository.save(entry);
                }
                saved.setJournalEntryId(entry.getId());
            }
        }

        // bkz. AUDIT_REPORT.md bulgu 1.1 - Payment.amount "gerçekte hareket eden" tutar;
        // partyAppliedAmount ise cariye uygulanan (kur farkı varsa farklı) tutar.
        saved.setPartyAppliedAmount(partyAmountForBalance);
        saved = paymentRepository.save(saved);

        if (account != null) {
            // bkz. PROGRESS madde 131 (test.md CODE-07) - bakiye ATOMİK native UPDATE
            // (save + @Version yerine) → eşzamanlı iki tahsilat/ödeme birbirini beklemeden
            // serileşir. Kasa (KASA) nakit ÇIKIŞInda (ODEME) bakiye negatife düşecekse KOŞULLU
            // UPDATE 0 satır günceller → 409 (tüm @Transactional rollback: payment + yevmiye).
            boolean cashOut = account.getAccountType() == AccountType.KASA
                    && paymentType == FinancePaymentType.ODEME
                    && computed.cashDelta.compareTo(BigDecimal.ZERO) < 0;
            int updated = cashOut
                    ? cashBankAccountRepository.applyBalanceDeltaIfNonNegative(account.getId(), computed.cashDelta)
                    : cashBankAccountRepository.applyBalanceDelta(account.getId(), computed.cashDelta);
            if (cashOut && updated == 0) {
                throw new BusinessRuleViolationException(
                        "Yetersiz Kasa Bakiyesi: kasa bakiyesi ödeme tutarından (" + computed.cashDelta.abs() + ") küçük.");
            }
        }

        // bkz. PROGRESS.md madde 39 - cari bakiye fatura ONAYINDA artirilir, bu odemenin
        // KARSILIGI olarak burada dusurulur (mevcut, DEGISTIRILMEYEN davranis). bkz. AUDIT_REPORT.md
        // bulgu 1.1 - kur farkı varsa `partyAmountForBalance` faturanın booked TL tutarıdır
        // (cari, gerçekte KENDİ para biriminden BAĞIMSIZ, doğru şekilde TAM sıfırlanır).
        // Denetim bulgusu: cari bakiyesini aşan tahsilat/ödeme uyarısız kabul ediliyordu (avans/fazla ödeme).
        if (warning == null && saved.getPartyId() != null
                && partyBalance(partyType, saved.getPartyId()).subtract(partyAmountForBalance).signum() < 0) {
            warning = "Tutar cari bakiyeyi aşıyor; fark avans/fazla ödeme olarak cari hesapta alacak bakiyesi bırakır.";
        }
        applyPartyBalanceDelta(partyType, saved.getPartyId(), partyAmountForBalance.negate());

        // bkz. GÖREV bölüm 3.B (V48) - "Fatura kapatma işlemi yalnızca Finans/Tahsilat Girişi
        // üzerinden yapılır": yeni Tahsilat/Ödeme kaydı işlendiğinde (doğrudan eşlenmiş veya
        // FIFO havuzuna giren) ilgili partinin faturaları AÇIK/KAPALI statüsü açısından
        // YENİDEN hesaplanır (bkz. InvoicePaymentStatusService).
        recomputeInvoicePaymentStatus(partyType, saved.getPartyId());

        PaymentDto dto = toDto(saved);
        dto.setWarning(warning);
        return dto;
    }

    /** bkz. GOREV bolum 5 - "Iptal/Reversal Istisnasi Guard": bakiye ENGELI YOKTUR (negatife
     * dusebilir), ama dusuyorsa Audit Gunlugu'ne KRITIK oncelikli bir kayit birakilir. */
    @PostMapping("/{id}/cancel")
    @Transactional
    public PaymentDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Payment original = paymentRepository
                .findById(id)
                .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                .filter(p -> companyId.equals(p.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Odeme bulunamadı: id=" + id));
        if (!"ACTIVE".equals(original.getStatus())) {
            throw new BusinessRuleViolationException("Bu odeme zaten iptal edilmiş: id=" + id);
        }

        original.setStatus("CANCELLED");
        paymentRepository.save(original);

        if (original.getJournalEntryId() != null) {
            journalEntryRepository.findById(original.getJournalEntryId()).ifPresent(originalEntry -> {
                // bkz. PROGRESS madde 131 (test.md GAP-13) - orijinal fişin ait olduğu dönem
                // muhasebe dönem kilidi VEYA e-Defter kilidi altındaysa ödeme iptal edilemez
                // (assertNotLocked her ikisini de kontrol eder).
                accountingPeriodLockService.assertNotLocked(companyId, originalEntry.getEntryDate());
                List<Line> reversedLines = originalEntry.getLines().stream()
                        .map(l -> l.getDebit() != null && l.getDebit().compareTo(BigDecimal.ZERO) > 0
                                ? Line.credit(l.getAccountCode(), l.getDebit())
                                : Line.debit(l.getAccountCode(), l.getCredit()))
                        .toList();
                // bkz. GÖREV bölüm 2 - "Storno / İptal Prefix Kuralı": otomatik ters kayıt
                // açıklaması orijinal işlem türü etiketinin başına "İptal - " ön eki alır.
                JournalEntry reversalEntry = financeJournalPostingService.post(
                        companyId,
                        java.time.LocalDate.now(),
                        PostingEventType.FINANCE_PAYMENT_POSTED,
                        original.getId(),
                        "İptal - " + describePayment(original.getPaymentType(), original.getPaymentMethod(), original),
                        CurrentUser.get().userId(),
                        reversedLines);
                // bkz. SalesInvoiceService#cancelApproved AYNI yorum - master prompt bölüm 8/9.
                reversalEntry.setReversalOfEntryId(originalEntry.getId());
                journalEntryRepository.save(reversalEntry);
            });
        }

        CashBankAccount account = original.getCashBankAccountId() == null ? null : cashBankAccountRepository.findById(original.getCashBankAccountId()).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElse(null);
        if (account != null) {
            BigDecimal cashDelta = resolveCashDelta(original);
            // ters kayit -> orijinal delta'nin TERSI uygulanir (bkz. madde 131 - atomik UPDATE).
            // Istisna: bakiye engeli KONTROL EDILMEZ (bkz. GOREV bolum 5), yalnizca sonuc negatifse loglanir.
            cashBankAccountRepository.applyBalanceDelta(account.getId(), cashDelta.negate());
            BigDecimal newBalance = cashBankAccountRepository.findById(account.getId())
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .map(CashBankAccount::getCurrentBalance).orElse(BigDecimal.ZERO);
            if (newBalance.compareTo(BigDecimal.ZERO) < 0) {
                auditLogService.critical(
                        companyId,
                        "NEGATIVE_CASH_BALANCE",
                        "Negatif Kasa Bakiyesi Mutabakat Ihtiyaci: hesap '" + account.getAccountName() + "' (id=" + account.getId()
                                + ") iptal/ters kayıt sonrasi bakiyesi " + newBalance + " oldu (odeme id=" + original.getId() + ").",
                        "CashBankAccount",
                        account.getId(),
                        CurrentUser.get().userId());
            }
        }

        // bkz. AUDIT_REPORT.md bulgu 1.1 doğrulaması sırasında bulunan GERÇEK hata - kur farkı
        // ayarlanmış bir ödemede `getAmount()` (gerçek kasa/banka hareketi) DEĞİL, carinin
        // GERÇEKTEN etkilendiği `partyAppliedAmount` kullanılmalı (yoksa iptalde cari bakiyede
        // kur farkı kadar bir kalıntı tutarsızlık kalır - eski, null-safe alanlarda amount'a düşer).
        BigDecimal partyReversalAmount = original.getPartyAppliedAmount() != null ? original.getPartyAppliedAmount() : original.getAmount();
        applyPartyBalanceDelta(original.getPartyType(), original.getPartyId(), partyReversalAmount);

        // bkz. GÖREV bölüm 3.B (V48) - bir tahsilat/ödeme İPTAL edildiğinde, o kayıt artık
        // FIFO havuzuna/doğrudan eşleşmeye KATILMADIĞINDAN önceden kapanmış faturalar tekrar
        // AÇIK'a dönebilir - bu yüzden iptalde de AYNI yeniden hesaplama tetiklenir.
        recomputeInvoicePaymentStatus(original.getPartyType(), original.getPartyId());

        return toDto(original);
    }

    /** bkz. GÖREV bölüm 3 (V48) - PartyType'a göre doğru (müşteri/tedarikçi) FIFO yeniden
     * hesaplamasına yönlendirir. */
    private void recomputeInvoicePaymentStatus(PartyType partyType, Long partyId) {
        Long companyId = CurrentUser.get().companyId();
        if (partyType == PartyType.CUSTOMER) {
            invoicePaymentStatusService.recomputeForCustomer(companyId, partyId);
        } else if (partyType == PartyType.SUPPLIER) {
            invoicePaymentStatusService.recomputeForSupplier(companyId, partyId);
        }
    }

    /** bkz. GÖREV bölüm 3 (V48) - V48 migration'ı ESKİ (bu görevden önce zaten var olan)
     * onaylı faturaları literal olarak "AÇIK" varsayılan bırakır (bkz. o migration'ın kendi
     * yorumu); bu admin/bakım ucu, o mevcut faturaları GERÇEK Payment kayıtlarına göre bir
     * kerelik (ve idempotent - istenildiği kadar tekrar çağrılabilir) doğru statüye/kalan
     * bakiyeye YENİDEN hesaplar. Kalıcı bir kullanıcı akışı DEĞİLDİR (buton yok) - deploy
     * sonrası bir kez elle tetiklenmesi beklenir (bkz. PROGRESS.md). */
    @PostMapping("/recompute-invoice-statuses")
    @Transactional
    public ResponseEntity<Void> recomputeInvoiceStatuses() {
        invoicePaymentStatusService.recomputeAllForCompany(CurrentUser.get().companyId());
        return ResponseEntity.ok().build();
    }

    // ------------------------------------------------------------------------------
    // Hesaplama ve fis satiri uretimi
    // ------------------------------------------------------------------------------

    private record ComputedAmounts(
            BigDecimal partyAmount,
            BigDecimal cashDelta,
            BigDecimal grossAmount,
            BigDecimal commissionAmount,
            BigDecimal commissionVatAmount,
            BigDecimal bankFeeAmount,
            BigDecimal bankFeeVatAmount,
            BigDecimal bankFeeVatRate,
            String currency,
            BigDecimal exchangeRate) {

        /** bkz. Bölüm E - `nativeAmount` (bu ödemenin KENDİ `currency`sinde) TL karşılığı;
         * `currency` TRY ise (exchangeRate null) değişmeden döner. */
        BigDecimal toTl(BigDecimal nativeAmount) {
            if (nativeAmount == null) return null;
            return exchangeRate == null ? nativeAmount : nativeAmount.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
        }
    }

    /** bkz. GOREV bolum 2 "Strict Math Guard": istemcinin gonderdigi Net/Komisyon degerleri
     * GUVENILMEZ, sunucu POS kartinin KENDI oranlarindan (ya da HAVALE'nin masraf/KDV
     * alanlarindan) TUM tutarlari SIFIRDAN yeniden hesaplar. `Brut = Net + Komisyon +
     * KomisyonKDV` esitligi boylece MATEMATIKSEL olarak GARANTI edilir (hesaplama zaten bu
     * esitlikten TURETILIR, ayrica dogrulanmasina gerek yoktur).
     *
     * <p>bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - seçilen Kasa/Banka
     * hesabının para birimi TRY DEĞİLSE, `request.getAmount()`/`getGrossAmount()`/
     * `getBankFeeAmount()` artık o hesabın KENDİ para biriminde yorumlanır (hesabın
     * `currentBalance`ı zaten NATIVE para birimi - bkz. {@link CashBankAccount}, FxRevaluationService
     * ile AYNI ilke) - `cashDelta` bu NATIVE tutarda kalır (hesap bakiyesi doğru güncellensin),
     * ama carinin blended TL bakiyesi ve yevmiye fişi tutarları için ayrıca {@link
     * ComputedAmounts#toTl} ile TL karşılığı üretilir (çağıran taraf, bkz. #create/
     * #buildPaymentPostingContext). Döviz POS/Kredi Kartı şimdilik kapsam dışı (bilinçli -
     * komisyon oranının hangi para biriminde uygulandığı ayrı, doğrulanması gereken bir konu).
     */
    private ComputedAmounts computeAmounts(Long companyId, PaymentDto request, FinancePaymentType paymentType, CashBankAccount account) {
        String method = request.getPaymentMethod();
        BigDecimal sign = paymentType == FinancePaymentType.ODEME ? BigDecimal.valueOf(-1) : BigDecimal.ONE;

        String currency = "TRY";
        BigDecimal rate = null;
        if (account != null && account.getCurrency() != null && !"TRY".equalsIgnoreCase(account.getCurrency())) {
            currency = account.getCurrency().toUpperCase();
            rate = exchangeRateService.buyingRateInTry(companyId, currency, request.getPaymentDate());
        }

        if ("KREDI_KARTI".equals(method) || "SANAL_POS".equals(method)) {
            if (account == null || account.getAccountType() != AccountType.POS) {
                throw new BusinessRuleViolationException("Kredi Karti/Sanal POS için bir POS karti seçilmelidir");
            }
            if (rate != null) {
                throw new BusinessRuleViolationException(
                        "Döviz POS/Kredi Kartı hesapları şu an desteklenmiyor - yalnızca TRY POS kartı seçin.");
            }
            BigDecimal gross = nz(request.getGrossAmount());
            if (gross.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("Brut Tutar sifirdan buyuk olmalıdır");
            }
            BigDecimal commissionRate = nz(account.getCommissionRate());
            BigDecimal commissionVatRate = nz(account.getCommissionVatRate());
            BigDecimal commission = round2(gross.multiply(commissionRate).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal commissionVat = round2(commission.multiply(commissionVatRate).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            // bkz. test.md FIN-01 - burada iki şey eksikti: (1) yön - ÖDEME'de kasadan/POS'tan
            // ÇIKAN tutar POZİTİF kalıyordu, kasa bakiyesi hatalı şekilde ARTIYORDU; (2) tutar -
            // ÖDEME'de komisyon net'ten DÜŞÜLMEMELİ, tam tersine kasadan çıkan toplam tutara
            // EKLENMELİ (aynen HAVALE_EFT dalındaki `amount.add(fee).add(feeVat).negate()` deseni -
            // TAHSILAT'ta komisyon kasaya girecek net'i azaltır, ÖDEME'de ise kasadan çıkan
            // toplamı artırır, çünkü komisyon her iki yönde de bizim maliyetimizdir).
            BigDecimal net = paymentType == FinancePaymentType.ODEME
                    ? gross.add(commission).add(commissionVat).negate()
                    : gross.subtract(commission).subtract(commissionVat);
            // parti (cari) daima BRUT tutar kadar hareket eder (ALACAK 120.01 Brut Tutar).
            return new ComputedAmounts(gross, net, gross, commission, commissionVat, null, null, null, currency, rate);
        }

        if ("HAVALE_EFT".equals(method)) {
            BigDecimal amount = nz(request.getAmount());
            if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("Tutar sifirdan buyuk olmalıdır");
            }
            BigDecimal fee = nz(request.getBankFeeAmount());
            if (fee.compareTo(BigDecimal.ZERO) > 0) {
                if (request.getBankFeeVatRate() == null) {
                    throw new BusinessRuleViolationException("Banka masrafı için KDV oranı seçilmelidir (KDV yoksa %0).");
                }
                BigDecimal feeVatRate = request.getBankFeeVatRate();
                BigDecimal feeVat = round2(fee.multiply(feeVatRate).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
                // ODEME: banka hesabindan (islem tutari + masraf + masraf KDV) CIKAR.
                // TAHSILAT (simetrik/opsiyonel): bankaya (tutar - masraf - masraf KDV) GIRER.
                BigDecimal cashDelta = paymentType == FinancePaymentType.ODEME
                        ? amount.add(fee).add(feeVat).negate()
                        : amount.subtract(fee).subtract(feeVat);
                return new ComputedAmounts(amount, cashDelta, amount, null, null, fee, feeVat, feeVatRate, currency, rate);
            }
            return new ComputedAmounts(amount, amount.multiply(sign), amount, null, null, null, null, null, currency, rate);
        }

        // NAKIT (veya tanimsiz/varsayilan) - dogrudan tutar kadar hareket.
        BigDecimal amount = nz(request.getAmount());
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("Tutar sifirdan buyuk olmalıdır");
        }
        return new ComputedAmounts(amount, amount.multiply(sign), null, null, null, null, null, null, currency, rate);
    }

    /** bkz. PROGRESS madde 114 bölüm 1 - Numaratör Yönetimi'nden dinamik fiş no. Numaratör
     * tanımlı değilse (IllegalStateException) NULL döner (graceful; SALES_RETURN deseniyle aynı). */
    private String generatePaymentNumber(Long companyId) {
        return documentNumberGenerator.generate(companyId, NumeratorObjectType.PAYMENT, null, "ODM", "PAYMENT");
    }

    /** bkz. PROGRESS madde 114 bölüm 4 - Tahsilat/Ödeme'nin FINANCE_PAYMENT_POSTED kural
     * motoru bağlamı. İş kuralı tutarları (#computeAmounts) + kullanıcının SEÇTİĞİ Kasa/Banka/
     * POS kartının gerçek TDHP kodları extraFields'a yazılır; kural satırları bunları
     * {SELECTED_CASH_ACCOUNT}/{PARTY_ACCOUNT}/... token'ları ve GROSS_AMOUNT/NET_CASH_AMOUNT/...
     * amount_basis'leri ile çözer. */
    private PostingContext buildPaymentPostingContext(
            Long companyId,
            Payment saved,
            FinancePaymentType paymentType,
            String method,
            CashBankAccount account,
            PartyType partyType,
            ComputedAmounts c) {
        boolean hasBankFee = c.bankFeeAmount != null && c.bankFeeAmount.compareTo(BigDecimal.ZERO) > 0;
        BigDecimal gross = c.grossAmount != null ? c.grossAmount : c.partyAmount;

        Map<String, Object> extra = new HashMap<>();
        extra.put("payment_method", method);
        extra.put("payment_direction", paymentType.name());
        extra.put("account_type", account.getAccountType() == null ? null : account.getAccountType().name());
        extra.put("has_bank_fee", hasBankFee ? "true" : "false");
        // hesap kodları (token çözümü)
        // bkz. "Hesap Eşleştirme Kuralları" Faz 3 (PARTY_ACCOUNT düzeltmesi) - bu, cariye özel
        // bir hesap tanımlıysa (Müşteri/Tedarikçi formundaki ZORUNLU alan) o hesaba, yoksa
        // varsayılan 120.01/320.01'e döner (bkz. AccountMappingResolverService).
        extra.put("party_account_code", accountMappingResolverService.resolveOverride(
                companyId, partyType, saved.getPartyId(), partyType == PartyType.CUSTOMER ? "120.01" : "320.01"));
        extra.put("selected_account_code", account.getAccountCode());
        extra.put("commission_expense_account_code", account.getCommissionExpenseAccountCode());
        extra.put("commission_vat_account_code", account.getCommissionVatAccountCode());
        // bkz. "Yevmiye Otomasyonu {} Token Sadeleştirmesi" - banka masrafı gider hesabı artık
        // {BANK_FEE_EXPENSE_ACCOUNT} token'ı DEĞİL, ilgili kural satırına yazılmış gerçek bir
        // hesap kodu (770.03) - Java tarafında hiçbir değer üretmiyoruz.
        // Banka masrafı KDV'si hâlâ orana göre değişiyor - kendi yerel formülü yerine artık
        // Vergi Hesap Bağlantısı'ndaki 191 tabanı override'ını da soran AYNI mekanizmayı
        // (VatRateAccountRouter) kullanıyor - tanımlı override yoksa AYNI eski formüle düşer.
        // Masraf yoksa KDV hesabı da gerekmez: Vergi Hesap Bağlantısı'nda 191/%0 tanımı olmayan şirkette masrafsız havale tahsilatı (ör. vitrin havale eşleştirmesi) engellenmesin.
        if (c.bankFeeAmount != null && c.bankFeeAmount.signum() > 0) {
            extra.put("bank_fee_vat_account_code",
                    vatRateAccountRouter.resolveAccountForBaseAndRate(companyId, "191", c.bankFeeVatRate));
        }
        // tutarlar (amount_basis çözümü) - bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233)
        // Bölüm E - yevmiye fişi HER ZAMAN TL'dir; hesap dövizliyse (c.exchangeRate != null)
        // burada TL karşılığına çevrilir (hesap bakiyesi için kullanılan `cashDelta`nın kendisi
        // NATIVE kalır, bkz. #computeAmounts/#create - yalnızca burada, fiş amaçlı, TL'ye çevrilir).
        extra.put("gross_amount", c.toTl(gross));
        extra.put("net_cash_amount", c.toTl(c.cashDelta.abs()));
        extra.put("commission_amount", c.toTl(nz(c.commissionAmount)));
        extra.put("commission_vat_amount", c.toTl(nz(c.commissionVatAmount)));
        extra.put("bank_fee_amount", c.toTl(nz(c.bankFeeAmount)));
        extra.put("bank_fee_vat_amount", c.toTl(nz(c.bankFeeVatAmount)));

        // bkz. Bölüm E - dövizli bir hesaptan geliyorsa fiş açıklamasına kaynak döviz tutarı +
        // kur izlenebilirlik için eklenir (TL toplamları zaten yevmiyede görünüyor, bu sadece şeffaflık).
        String description = describePayment(paymentType, method, saved);
        if (c.exchangeRate != null) {
            description += " (" + c.currency + " " + gross + " @ " + c.exchangeRate + ")";
        }

        return PostingContext.builder()
                .companyId(companyId)
                .eventType(PostingEventType.FINANCE_PAYMENT_POSTED)
                .sourceDocumentId(saved.getId())
                .entryDate(saved.getPaymentDate())
                .createdBy(CurrentUser.get().userId())
                .description(description)
                .partyType(partyType)
                .partyId(saved.getPartyId())
                .extraFields(extra)
                .build();
    }

    /** bkz. AUDIT_REPORT.md bulgu 1.1 "kur farkı" - kural motorunun ürettiği fiş ÜZERİNE
     * uygulanan post-resolution katmanı. Yalnızca YALIN (2 satırlı) NAKİT/HAVALE akışında,
     * matchedInvoiceId dövizli bir faturaya işaret ediyorsa: cari (120/320) satırı faturanın
     * KENDİ tarihindeki kurla booked TL tutarına sabitlenir, fark 646 (Kambiyo Karı)/656
     * (Kambiyo Zararı) satırıyla dengelenir. Döndürülen değer null değilse cari bakiyeye
     * uygulanacak tutar (booked TL). */
    private BigDecimal applyKurFarkiToEntry(Long companyId, JournalEntry entry, Long matchedInvoiceId, PartyType partyType, BigDecimal collectedTl) {
        if (matchedInvoiceId == null || entry.getLines().size() != 2) {
            return null;
        }
        String currency;
        java.time.LocalDate invoiceDate;
        BigDecimal grandTotal;
        if (partyType == PartyType.CUSTOMER) {
            var invoice = invoiceRepository.findById(matchedInvoiceId).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElse(null);
            if (invoice == null) return null;
            currency = invoice.getCurrency();
            invoiceDate = invoice.getInvoiceDate();
            grandTotal = invoice.getGrandTotal();
        } else {
            var invoice = purchaseInvoiceRepository.findById(matchedInvoiceId).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElse(null);
            if (invoice == null) return null;
            currency = invoice.getCurrency();
            invoiceDate = invoice.getInvoiceDate();
            grandTotal = invoice.getGrandTotal();
        }
        if (currency == null || "TRY".equalsIgnoreCase(currency)) {
            return null;
        }
        BigDecimal rate = exchangeRateService.buyingRateInTry(companyId, currency, invoiceDate);
        BigDecimal bookedTl = grandTotal.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal difference = collectedTl.subtract(bookedTl);
        if (difference.signum() == 0) {
            return null;
        }
        JournalEntryLine partyLine = entry.getLines().stream()
                .filter(l -> l.getPartyId() != null)
                .findFirst()
                .orElse(null);
        if (partyLine == null) {
            return null;
        }
        boolean partyLineIsCredit = nz(partyLine.getCredit()).signum() > 0;
        if (partyLineIsCredit) {
            partyLine.setCredit(bookedTl);
        } else {
            partyLine.setDebit(bookedTl);
        }
        boolean gain = partyLineIsCredit ? difference.signum() > 0 : difference.signum() < 0;
        BigDecimal absDifference = difference.abs();
        JournalEntryLine fxLine = new JournalEntryLine();
        // bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm B - eskiden buradaki hesap
        // kodu Java'ya hardcoded'dı (Yevmiye Otomasyonu motorunun tamamen dışında, hiçbir
        // ekrandan değiştirilemiyordu) - madde 227/231'deki {PARTY_ACCOUNT} düzeltmesiyle AYNI
        // şekle sahip bir gedikti. Artık sistem parametresi (Sistem Kontrol Paneli > Muhasebe).
        fxLine.setAccountCode(gain
                ? accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.FX_GAIN)
                : accountRoleService.require(companyId, com.serp.domain.accounting.AccountRole.FX_LOSS));
        if (gain) {
            fxLine.setCredit(absDifference);
        } else {
            fxLine.setDebit(absDifference);
        }
        entry.addLine(fxLine);
        return bookedTl;
    }


    private BigDecimal resolveCashDelta(Payment payment) {
        // Orijinal islemde uygulanmis GERCEK delta'yi geri turetir (cashDelta ayri
        // saklanmadigindan, ayni hesaplama mantigi burada TERSINDEN uygulanir).
        if (payment.getGrossAmount() != null && payment.getCommissionAmount() != null) {
            // bkz. test.md FIN-01 - burada da #computeAmounts'taki AYNI yön hatası vardı: ÖDEME
            // için yön hiç kontrol edilmiyordu (computeAmounts düzeltilmeden ÖNCE bu iki formül
            // "tutarlı şekilde yanlış" olduğundan iptal/ters kayıt kendi içinde denk kalıyordu -
            // computeAmounts düzeltilince bu da AYNI yön+tutar mantığıyla güncellenmesi gerekti).
            return payment.getPaymentType() == FinancePaymentType.ODEME
                    ? payment.getGrossAmount().add(nz(payment.getCommissionAmount())).add(nz(payment.getCommissionVatAmount())).negate()
                    : payment.getGrossAmount().subtract(nz(payment.getCommissionAmount())).subtract(nz(payment.getCommissionVatAmount()));
        }
        if (payment.getBankFeeAmount() != null && payment.getBankFeeAmount().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal totalFee = nz(payment.getBankFeeAmount()).add(nz(payment.getBankFeeVatAmount()));
            return payment.getPaymentType() == FinancePaymentType.ODEME
                    ? payment.getAmount().add(totalFee).negate()
                    : payment.getAmount().subtract(totalFee);
        }
        return payment.getPaymentType() == FinancePaymentType.ODEME ? payment.getAmount().negate() : payment.getAmount();
    }

    private BigDecimal partyBalance(PartyType partyType, Long partyId) {
        if (partyType == PartyType.CUSTOMER) {
            return customerRepository.findById(partyId).map(c -> nz(c.getBalance())).orElse(BigDecimal.ZERO);
        }
        return supplierRepository.findById(partyId).map(s -> nz(s.getBalance())).orElse(BigDecimal.ZERO);
    }

    private void applyPartyBalanceDelta(PartyType partyType, Long partyId, BigDecimal delta) {
        if (partyId == null) return;
        if (partyType == PartyType.CUSTOMER) {
            customerRepository.findById(partyId).ifPresent(customer -> {
                customer.setBalance(nz(customer.getBalance()).add(delta));
                customerRepository.save(customer);
            });
        } else if (partyType == PartyType.SUPPLIER) {
            supplierRepository.findById(partyId).ifPresent(supplier -> {
                supplier.setBalance(nz(supplier.getBalance()).add(delta));
                supplierRepository.save(supplier);
            });
        }
    }

    /** bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 2 - "İşlem Türü Başlık
     * Standartları": Belge No zaten "Belge No / Kaynak" sütununda gösterildiği için açıklamada
     * TEKRAR edilmez (eskiden "... - odeme id=X" ekleniyordu); yalnızca GÖREV'in verdiği
     * standart Kasa/Banka işlem türü etiketi yazılır. Kredi Kartı/POS için GÖREV'in tablosunda
     * literal bir etiket YOK - bilinçli bir uzatma olarak "Kredi Kartı Tahsilatı/Ödemesi"
     * kullanılır (bkz. PROGRESS.md). */
    private String describePayment(FinancePaymentType paymentType, String method, Payment payment) {
        boolean isTahsilat = paymentType == FinancePaymentType.TAHSILAT;
        if ("NAKIT".equals(method)) {
            return isTahsilat ? "Nakit Tahsilat" : "Nakit Ödeme";
        }
        if ("HAVALE_EFT".equals(method)) {
            return isTahsilat ? "Gelen Havale" : "Gönderilen EFT";
        }
        if ("KREDI_KARTI".equals(method)) {
            return isTahsilat ? "Kredi Kartı Tahsilatı" : "Kredi Kartı Ödemesi";
        }
        return isTahsilat ? "Tahsilat" : "Ödeme";
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal round2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private PaymentDto toDto(Payment payment) {
        PaymentDto dto = new PaymentDto();
        dto.setId(payment.getId());
        dto.setPaymentNumber(payment.getPaymentNumber());
        dto.setIsBalanceOffset(Boolean.TRUE.equals(payment.getIsBalanceOffset()));
        dto.setPaymentType(payment.getPaymentType() == null ? null : payment.getPaymentType().name());
        dto.setPaymentMethod(payment.getPaymentMethod());
        dto.setPaymentMethodId(payment.getPaymentMethodId());
        dto.setPartyType(payment.getPartyType() == null ? null : payment.getPartyType().name());
        dto.setPartyId(payment.getPartyId());
        dto.setCashBankAccountId(payment.getCashBankAccountId());
        dto.setAmount(payment.getAmount());
        dto.setPaymentDate(payment.getPaymentDate());
        dto.setMatchedInvoiceId(payment.getMatchedInvoiceId());
        dto.setStatus(payment.getStatus());
        dto.setReversalOfPaymentId(payment.getReversalOfPaymentId());
        dto.setJournalEntryId(payment.getJournalEntryId());
        dto.setGrossAmount(payment.getGrossAmount());
        dto.setCommissionAmount(payment.getCommissionAmount());
        dto.setCommissionVatAmount(payment.getCommissionVatAmount());
        dto.setBankFeeAmount(payment.getBankFeeAmount());
        dto.setBankFeeVatAmount(payment.getBankFeeVatAmount());
        dto.setBankFeeVatRate(payment.getBankFeeVatRate());
        dto.setReferenceNo(payment.getReferenceNo());
        dto.setCounterpartyIban(payment.getCounterpartyIban());
        dto.setCurrency(payment.getCurrency());
        dto.setExchangeRate(payment.getExchangeRate());
        dto.setPartyAppliedAmount(payment.getPartyAppliedAmount());
        if (payment.getJournalEntryId() != null) {
            journalEntryRepository.findById(payment.getJournalEntryId()).ifPresent(je -> dto.setJournalEntryNumber(je.getEntryNumber()));
        }
        return dto;
    }
}
