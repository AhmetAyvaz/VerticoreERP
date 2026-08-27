package com.serp.web;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.AccountType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.FinancePaymentType;
import com.serp.domain.finance.Payment;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import com.serp.repository.PaymentRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.security.CurrentUser;
import com.serp.service.AuditLogService;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ExchangeRateService;
import com.serp.service.FieldDefinitionValidationService;
import com.serp.service.FinanceJournalPostingService;
import com.serp.service.FinanceJournalPostingService.Line;
import com.serp.service.InvoicePaymentStatusService;
import com.serp.service.SystemParameterService;
import com.serp.web.dto.PaymentDto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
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
            ExchangeRateService exchangeRateService) {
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
    }

    @GetMapping
    public List<PaymentDto> list() {
        // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı &
        // Tablo Layout Refactoring" master prompt bölüm 3 - "Strict DESC Order".
        Long companyId = CurrentUser.get().companyId();
        return paymentRepository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .filter(p -> companyId.equals(p.getCompanyId()))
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
                        .orElseThrow(() -> new BusinessRuleViolationException("Kasa/Banka/POS hesabi bulunamadi"));

        ComputedAmounts computed = computeAmounts(request, paymentType, account);

        // bkz. GOREV bolum 5 - "Kasa Yetersiz Bakiye Guard'i": YALNIZCA yeni NAKIT
        // odemelerde (kasadan para CIKISI) uygulanir; tahsilat veya banka/POS islemleri bu
        // kisitin DISINDADIR.
        if (account != null
                && account.getAccountType() == AccountType.KASA
                && paymentType == FinancePaymentType.ODEME
                && computed.cashDelta.compareTo(BigDecimal.ZERO) < 0
                && account.getCurrentBalance().add(computed.cashDelta).compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleViolationException(
                    "Yetersiz Kasa Bakiyesi: kasa bakiyesi (" + account.getCurrentBalance() + ") odeme tutarindan (" + computed.cashDelta.abs()
                            + ") kucuk");
        }

        // bkz. sinif yorumu (c) - fis satirlari yontem/yon'e gore degisir (bkz.
        // #buildLines); her durumda SUM(Debit)==SUM(Credit) FinanceJournalPostingService
        // tarafindan ZORLANIR (bkz. o sinifin bolum 6/ACID notlari).
        List<Line> lines = buildLines(paymentType, request.getPaymentMethod(), account, partyType, request.getPartyId(), computed);

        // bkz. AUDIT_REPORT.md bulgu 1.1 - kullanıcı talimatı: "kur farkı otomatik
        // hesaplanarak yevmiyeleştirilebilsin". matchedInvoiceId dövizli bir faturaya işaret
        // ediyorsa, cari (120/320) satırı faturanın KENDİ tarihindeki kurla booked edilmiş TL
        // tutarına sabitlenir (receivable/payable BİREBİR sıfırlanır), fark 646 (Kambiyo Karı)/
        // 656 (Kambiyo Zararı) hesabına otomatik bir satırla yevmiyeleştirilir. Kasa/Banka
        // bacağı GERÇEKTE hareket eden TL tutarı olarak (değişmeden) kalır.
        BigDecimal partyAmountForBalance = computed.partyAmount;
        KurFarkiAdjustment kurFarki = resolveKurFarkiAdjustment(request.getMatchedInvoiceId(), partyType, computed.partyAmount, lines);
        if (kurFarki != null) {
            lines = kurFarki.lines();
            partyAmountForBalance = kurFarki.bookedTl();
        }

        Payment payment = new Payment();
        payment.setCompanyId(companyId);
        payment.setPaymentType(paymentType);
        payment.setPaymentMethod(request.getPaymentMethod());
        payment.setPartyType(partyType);
        payment.setPartyId(request.getPartyId());
        payment.setCashBankAccountId(request.getCashBankAccountId());
        payment.setAmount(computed.partyAmount);
        // bkz. AUDIT_REPORT.md bulgu 1.1 doğrulaması sırasında bulunan GERÇEK hata - Payment.
        // amount her zaman "gerçekte hareket eden" tutardır (kur farkı varsa cariye uygulanan
        // tutardan FARKLI olabilir); cancel()'ın doğru tersine çevirebilmesi için ayrıca saklanır.
        payment.setPartyAppliedAmount(partyAmountForBalance);
        payment.setGrossAmount(computed.grossAmount);
        payment.setCommissionAmount(computed.commissionAmount);
        payment.setCommissionVatAmount(computed.commissionVatAmount);
        payment.setBankFeeAmount(computed.bankFeeAmount);
        payment.setBankFeeVatAmount(computed.bankFeeVatAmount);
        payment.setBankFeeVatRate(computed.bankFeeVatRate);
        payment.setReferenceNo(request.getReferenceNo());
        payment.setCounterpartyIban(request.getCounterpartyIban());
        payment.setPaymentDate(request.getPaymentDate());
        payment.setMatchedInvoiceId(request.getMatchedInvoiceId());
        payment.setCreatedBy(CurrentUser.get().userId());
        payment.setCreatedAt(LocalDateTime.now());
        payment.setStatus("ACTIVE");
        payment.setIdempotencyKey(idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
        Payment saved = paymentRepository.save(payment);

        if (!lines.isEmpty()) {
            JournalEntry entry = financeJournalPostingService.post(
                    companyId,
                    request.getPaymentDate(),
                    PostingEventType.FINANCE_PAYMENT_POSTED,
                    saved.getId(),
                    describePayment(paymentType, request.getPaymentMethod(), saved),
                    CurrentUser.get().userId(),
                    lines);
            saved.setJournalEntryId(entry.getId());
            saved = paymentRepository.save(saved);
        }

        if (account != null) {
            account.setCurrentBalance(account.getCurrentBalance().add(computed.cashDelta));
            cashBankAccountRepository.save(account);
        }

        // bkz. PROGRESS.md madde 39 - cari bakiye fatura ONAYINDA artirilir, bu odemenin
        // KARSILIGI olarak burada dusurulur (mevcut, DEGISTIRILMEYEN davranis). bkz. AUDIT_REPORT.md
        // bulgu 1.1 - kur farkı varsa `partyAmountForBalance` faturanın booked TL tutarıdır
        // (cari, gerçekte KENDİ para biriminden BAĞIMSIZ, doğru şekilde TAM sıfırlanır).
        applyPartyBalanceDelta(partyType, saved.getPartyId(), partyAmountForBalance.negate());

        // bkz. GÖREV bölüm 3.B (V48) - "Fatura kapatma işlemi yalnızca Finans/Tahsilat Girişi
        // üzerinden yapılır": yeni Tahsilat/Ödeme kaydı işlendiğinde (doğrudan eşlenmiş veya
        // FIFO havuzuna giren) ilgili partinin faturaları AÇIK/KAPALI statüsü açısından
        // YENİDEN hesaplanır (bkz. InvoicePaymentStatusService).
        recomputeInvoicePaymentStatus(partyType, saved.getPartyId());

        return toDto(saved);
    }

    /** bkz. GOREV bolum 5 - "Iptal/Reversal Istisnasi Guard": bakiye ENGELI YOKTUR (negatife
     * dusebilir), ama dusuyorsa Audit Gunlugu'ne KRITIK oncelikli bir kayit birakilir. */
    @PostMapping("/{id}/cancel")
    @Transactional
    public PaymentDto cancel(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Payment original = paymentRepository
                .findById(id)
                .filter(p -> companyId.equals(p.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Odeme bulunamadi: id=" + id));
        if (!"ACTIVE".equals(original.getStatus())) {
            throw new BusinessRuleViolationException("Bu odeme zaten iptal edilmis: id=" + id);
        }

        original.setStatus("CANCELLED");
        paymentRepository.save(original);

        if (original.getJournalEntryId() != null) {
            journalEntryRepository.findById(original.getJournalEntryId()).ifPresent(originalEntry -> {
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

        CashBankAccount account = original.getCashBankAccountId() == null ? null : cashBankAccountRepository.findById(original.getCashBankAccountId()).orElse(null);
        if (account != null) {
            BigDecimal cashDelta = resolveCashDelta(original);
            // ters kayit -> orijinal delta'nin TERSI uygulanir. Istisna: bakiye engeli
            // KONTROL EDILMEZ (bkz. GOREV bolum 5), yalnizca sonuc negatifse loglanir.
            account.setCurrentBalance(account.getCurrentBalance().subtract(cashDelta));
            cashBankAccountRepository.save(account);
            if (account.getCurrentBalance().compareTo(BigDecimal.ZERO) < 0) {
                auditLogService.critical(
                        companyId,
                        "NEGATIVE_CASH_BALANCE",
                        "Negatif Kasa Bakiyesi Mutabakat Ihtiyaci: hesap '" + account.getAccountName() + "' (id=" + account.getId()
                                + ") iptal/ters kayit sonrasi bakiyesi " + account.getCurrentBalance() + " oldu (odeme id=" + original.getId() + ").",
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
            BigDecimal bankFeeVatRate) {}

    /** bkz. GOREV bolum 2 "Strict Math Guard": istemcinin gonderdigi Net/Komisyon degerleri
     * GUVENILMEZ, sunucu POS kartinin KENDI oranlarindan (ya da HAVALE'nin masraf/KDV
     * alanlarindan) TUM tutarlari SIFIRDAN yeniden hesaplar. `Brut = Net + Komisyon +
     * KomisyonKDV` esitligi boylece MATEMATIKSEL olarak GARANTI edilir (hesaplama zaten bu
     * esitlikten TURETILIR, ayrica dogrulanmasina gerek yoktur). */
    private ComputedAmounts computeAmounts(PaymentDto request, FinancePaymentType paymentType, CashBankAccount account) {
        String method = request.getPaymentMethod();
        BigDecimal sign = paymentType == FinancePaymentType.ODEME ? BigDecimal.valueOf(-1) : BigDecimal.ONE;

        if ("KREDI_KARTI".equals(method) || "SANAL_POS".equals(method)) {
            if (account == null || account.getAccountType() != AccountType.POS) {
                throw new BusinessRuleViolationException("Kredi Karti/Sanal POS icin bir POS karti secilmelidir");
            }
            BigDecimal gross = nz(request.getGrossAmount());
            if (gross.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("Brut Tutar sifirdan buyuk olmalidir");
            }
            BigDecimal commissionRate = nz(account.getCommissionRate());
            BigDecimal commissionVatRate = nz(account.getCommissionVatRate());
            BigDecimal commission = round2(gross.multiply(commissionRate).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal commissionVat = round2(commission.multiply(commissionVatRate).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
            BigDecimal net = gross.subtract(commission).subtract(commissionVat);
            // parti (cari) daima BRUT tutar kadar hareket eder (ALACAK 120.01 Brut Tutar).
            return new ComputedAmounts(gross, net, gross, commission, commissionVat, null, null, null);
        }

        if ("HAVALE_EFT".equals(method)) {
            BigDecimal amount = nz(request.getAmount());
            if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("Tutar sifirdan buyuk olmalidir");
            }
            BigDecimal fee = nz(request.getBankFeeAmount());
            if (fee.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal feeVatRate = request.getBankFeeVatRate() == null ? new BigDecimal("20") : request.getBankFeeVatRate();
                BigDecimal feeVat = round2(fee.multiply(feeVatRate).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
                // ODEME: banka hesabindan (islem tutari + masraf + masraf KDV) CIKAR.
                // TAHSILAT (simetrik/opsiyonel): bankaya (tutar - masraf - masraf KDV) GIRER.
                BigDecimal cashDelta = paymentType == FinancePaymentType.ODEME
                        ? amount.add(fee).add(feeVat).negate()
                        : amount.subtract(fee).subtract(feeVat);
                return new ComputedAmounts(amount, cashDelta, amount, null, null, fee, feeVat, feeVatRate);
            }
            return new ComputedAmounts(amount, amount.multiply(sign), amount, null, null, null, null, null);
        }

        // NAKIT (veya tanimsiz/varsayilan) - dogrudan tutar kadar hareket.
        BigDecimal amount = nz(request.getAmount());
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("Tutar sifirdan buyuk olmalidir");
        }
        return new ComputedAmounts(amount, amount.multiply(sign), null, null, null, null, null, null);
    }

    private record KurFarkiAdjustment(List<Line> lines, BigDecimal bookedTl) {}

    /** bkz. AUDIT_REPORT.md bulgu 1.1 "kur farkı otomatik hesaplanarak yevmiyeleştirilebilsin".
     * Yalnızca YALIN (komisyonsuz/masrafsız) 2 satırlı NAKİT/HAVALE_EFT akışında uygulanır -
     * bkz. sınıf yorumu; POS komisyonu/banka masrafı ile kur farkı matematiğini AYNI ANDA
     * karıştırmak GERÇEK bir hata riski taşırdı, bu yüzden BİLİNÇLİ olarak dar tutuldu (diğer
     * akışlarda `lines` DEĞİŞTİRİLMEDEN döner - {@code null}). */
    private KurFarkiAdjustment resolveKurFarkiAdjustment(Long matchedInvoiceId, PartyType partyType, BigDecimal collectedTl, List<Line> lines) {
        if (matchedInvoiceId == null || lines.size() != 2) {
            return null;
        }
        String currency;
        java.time.LocalDate invoiceDate;
        BigDecimal grandTotal;
        if (partyType == PartyType.CUSTOMER) {
            var invoice = invoiceRepository.findById(matchedInvoiceId).orElse(null);
            if (invoice == null) return null;
            currency = invoice.getCurrency();
            invoiceDate = invoice.getInvoiceDate();
            grandTotal = invoice.getGrandTotal();
        } else {
            var invoice = purchaseInvoiceRepository.findById(matchedInvoiceId).orElse(null);
            if (invoice == null) return null;
            currency = invoice.getCurrency();
            invoiceDate = invoice.getInvoiceDate();
            grandTotal = invoice.getGrandTotal();
        }
        if (currency == null || "TRY".equalsIgnoreCase(currency)) {
            return null;
        }
        BigDecimal rate = exchangeRateService.sellingRateInTry(currency, invoiceDate);
        BigDecimal bookedTl = grandTotal.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal difference = collectedTl.subtract(bookedTl);
        if (difference.signum() == 0) {
            return null;
        }
        // TAHSILAT'ta partyLine CREDIT'tir (120 azalır); ODEME'de DEBIT'tir (320 azalır) -
        // hangisi olursa olsun partyLine'ın tutarı booked TL'ye SABİTLENİR, fark 646/656 ile dengelenir.
        List<Line> adjusted = new java.util.ArrayList<>();
        for (Line line : lines) {
            if (line.partyId() != null) {
                adjusted.add(new Line(line.accountCode(), line.debit(), bookedTl, line.partyType(), line.partyId()));
            } else {
                adjusted.add(line);
            }
        }
        boolean partyLineIsCredit = lines.stream().filter(l -> l.partyId() != null).findFirst().map(l -> !l.debit()).orElse(true);
        // partyLineIsCredit==true -> TAHSILAT deseni (120 CREDIT); false -> ODEME deseni (320 DEBIT).
        boolean gain = partyLineIsCredit ? difference.signum() > 0 : difference.signum() < 0;
        BigDecimal absDifference = difference.abs();
        adjusted.add(gain
                // Kambiyo Karı: TAHSILAT'ta partyLine'ı DENGELEMEK için CREDIT, ODEME'de de
                // partyLine (DEBIT, azalan) ile dengelemek için CREDIT.
                ? Line.credit("646.01", absDifference)
                : Line.debit("656.01", absDifference));
        return new KurFarkiAdjustment(adjusted, bookedTl);
    }

    private List<Line> buildLines(
            FinancePaymentType paymentType, String method, CashBankAccount account, PartyType partyType, Long partyId, ComputedAmounts c) {
        if (account == null) {
            // Hesap secilmemis (opsiyonel alan aciklikta birakilmis eski kayitlar/CEK_SENET
            // yontemi gibi bu ekrandan degil Cek/Senet ekranindan yonetilen akislar) - fis
            // KESILMEZ, yalnizca cari hareket + (varsa) manuel mutabakat beklenir.
            return List.of();
        }
        String partyAccountCode = partyType == PartyType.CUSTOMER ? "120.01" : "320.01";

        if (("KREDI_KARTI".equals(method) || "SANAL_POS".equals(method)) && account.getAccountType() == AccountType.POS) {
            // bkz. GOREV bolum 4 - "Komisyonlu Sanal POS Tahsilati (4 Ayakli Dengeli Fis)".
            return List.of(
                    Line.debit(account.getAccountCode(), c.cashDelta),
                    Line.debit(account.getCommissionExpenseAccountCode(), c.commissionAmount),
                    Line.debit(account.getCommissionVatAccountCode(), c.commissionVatAmount),
                    Line.creditParty(partyAccountCode, c.grossAmount, partyType, partyId));
        }

        if ("HAVALE_EFT".equals(method) && c.bankFeeAmount != null && c.bankFeeAmount.compareTo(BigDecimal.ZERO) > 0) {
            if (paymentType == FinancePaymentType.ODEME) {
                // bkz. GOREV bolum 4 - "Masrafli Banka Havale/EFT Odemesi".
                return List.of(
                        Line.debitParty(partyAccountCode, c.partyAmount, partyType, partyId),
                        Line.debit("770.03", c.bankFeeAmount),
                        Line.debit("191." + vatRateSuffix(c.bankFeeVatRate), c.bankFeeVatAmount),
                        Line.credit(account.getAccountCode(), c.partyAmount.add(c.bankFeeAmount).add(c.bankFeeVatAmount)));
            }
            // Simetrik (bilinclia genisletme): masrafli TAHSILAT.
            return List.of(
                    Line.debit(account.getAccountCode(), c.partyAmount.subtract(c.bankFeeAmount).subtract(c.bankFeeVatAmount)),
                    Line.debit("770.03", c.bankFeeAmount),
                    Line.debit("191." + vatRateSuffix(c.bankFeeVatRate), c.bankFeeVatAmount),
                    Line.creditParty(partyAccountCode, c.partyAmount, partyType, partyId));
        }

        // Duz (masrafsiz) Nakit/Havale - 2 satirli basit hareket.
        if (paymentType == FinancePaymentType.ODEME) {
            return List.of(Line.debitParty(partyAccountCode, c.partyAmount, partyType, partyId), Line.credit(account.getAccountCode(), c.partyAmount));
        }
        return List.of(Line.debit(account.getAccountCode(), c.partyAmount), Line.creditParty(partyAccountCode, c.partyAmount, partyType, partyId));
    }

    /** bkz. GOREV bolum 5 - KDV oran-bazli ALT_HESAP kodlamasi (191.01=%1, 191.10=%10,
     * 191.20=%20 - bkz. PROGRESS.md madde 61 "391/191 celiskisi" notuyla AYNI oran-kodlama
     * kuralinin burada da uygulanmasi). */
    private String vatRateSuffix(BigDecimal ratePercent) {
        int rate = ratePercent == null ? 20 : ratePercent.setScale(0, RoundingMode.HALF_UP).intValue();
        return String.format("%02d", rate);
    }

    private BigDecimal resolveCashDelta(Payment payment) {
        // Orijinal islemde uygulanmis GERCEK delta'yi geri turetir (cashDelta ayri
        // saklanmadigindan, ayni hesaplama mantigi burada TERSINDEN uygulanir).
        if (payment.getGrossAmount() != null && payment.getCommissionAmount() != null) {
            return payment.getGrossAmount().subtract(nz(payment.getCommissionAmount())).subtract(nz(payment.getCommissionVatAmount()));
        }
        if (payment.getBankFeeAmount() != null && payment.getBankFeeAmount().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal totalFee = nz(payment.getBankFeeAmount()).add(nz(payment.getBankFeeVatAmount()));
            return payment.getPaymentType() == FinancePaymentType.ODEME
                    ? payment.getAmount().add(totalFee).negate()
                    : payment.getAmount().subtract(totalFee);
        }
        return payment.getPaymentType() == FinancePaymentType.ODEME ? payment.getAmount().negate() : payment.getAmount();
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
        dto.setPaymentType(payment.getPaymentType() == null ? null : payment.getPaymentType().name());
        dto.setPaymentMethod(payment.getPaymentMethod());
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
        if (payment.getJournalEntryId() != null) {
            journalEntryRepository.findById(payment.getJournalEntryId()).ifPresent(je -> dto.setJournalEntryNumber(je.getEntryNumber()));
        }
        return dto;
    }
}
