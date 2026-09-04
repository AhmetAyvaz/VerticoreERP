package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.engine.PostingContext;
import com.serp.repository.CashBankAccountRepository;
import com.serp.repository.ProfessionalReceiptRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-SMM ve e-Müstahsil Makbuzu.
 * <ul>
 *   <li><b>MUSTAHSIL</b> (defter tutmayan çiftçiden alım, KDV'siz): dinamik Mal/Stok hesabı
 *       BORÇ (brüt) / 360.09 (GVK stopajı) + [Kasa/Banka] (net) ALACAK.</li>
 *   <li><b>SMM</b> (serbest meslek hizmeti): dinamik Hizmet/Gider hesabı BORÇ (brüt) + dinamik
 *       İndirilecek KDV hesabı BORÇ (KDV) / 360.09 (GVK stopajı) + [Kasa/Banka]
 *       (net = brüt + KDV − stopaj) ALACAK.</li>
 * </ul>
 *
 * <p>bkz. PROGRESS madde 140 - yaşam döngüsü artık TASLAK→ONAY (StockVoucherService ile AYNI
 * mimari): {@link #create} yalnızca hesaplar, muhasebe/kasa-banka bakiye etkisi YOK; {@link
 * #approve} onayda tek atomik işlemde yevmiyeyi postalar + bakiyeyi düşer. Hesap kodları KODA
 * GÖMÜLÜ DEĞİL - {@code PROFESSIONAL_RECEIPT_MUSTAHSIL_*}/{@code PROFESSIONAL_RECEIPT_SMM_*}
 * posting event'leri üzerinden {@code /accounting/posting-rules} (Yevmiye Otomasyonu)
 * tablosundan okunur (bkz. V127 seed'i).
 *
 * <p>e-Belge (GİB) gönderimi Faz 2 (dış sistem); burada makbuz + yevmiye + stopaj üretilir.
 */
@Service
public class ProfessionalReceiptService {

    private final ProfessionalReceiptRepository repository;
    private final CashBankAccountRepository cashBankAccountRepository;
    private final JournalPostingService journalPostingService;
    private final SystemParameterService systemParameterService;
    private final DocumentNumberGenerator documentNumberGenerator;

    public ProfessionalReceiptService(ProfessionalReceiptRepository repository,
            CashBankAccountRepository cashBankAccountRepository,
            JournalPostingService journalPostingService,
            SystemParameterService systemParameterService,
            DocumentNumberGenerator documentNumberGenerator) {
        this.repository = repository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.journalPostingService = journalPostingService;
        this.systemParameterService = systemParameterService;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    public java.util.List<ProfessionalReceipt> list(Long companyId) {
        return repository.findByCompanyIdOrderByReceiptDateDescIdDesc(companyId);
    }

    public ProfessionalReceipt get(Long companyId, Long id) {
        return repository.findById(id)
                .filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Makbuz bulunamadı: id=" + id));
    }

    // ─────────────────────────── TASLAK CRUD ───────────────────────────

    @Transactional
    public ProfessionalReceipt create(Long companyId, ProfessionalReceipt r, Long userId) {
        r.setId(null);
        r.setCompanyId(companyId);
        r.setCreatedBy(userId);
        r.setStatus("DRAFT");
        r.setJournalEntryId(null);
        r.setReversalEntryId(null);
        applyCalculations(companyId, r);
        assignReceiptNumberIfBlank(companyId, r);
        return repository.save(r);
    }

    @Transactional
    public ProfessionalReceipt update(Long companyId, Long id, ProfessionalReceipt patch, Long userId) {
        ProfessionalReceipt r = get(companyId, id);
        requireDraft(r);
        r.setReceiptType("SMM".equalsIgnoreCase(patch.getReceiptType()) ? "SMM" : "MUSTAHSIL");
        r.setReceiptDate(patch.getReceiptDate() == null ? r.getReceiptDate() : patch.getReceiptDate());
        r.setPartyName(patch.getPartyName());
        r.setPartyTckn(patch.getPartyTckn());
        r.setPartyId(patch.getPartyId());
        r.setDescription(patch.getDescription());
        r.setGrossAmount(patch.getGrossAmount());
        r.setWithholdingRate(patch.getWithholdingRate());
        r.setVatRate(patch.getVatRate());
        r.setCashBankAccountId(patch.getCashBankAccountId());
        applyCalculations(companyId, r);
        return repository.save(r);
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        ProfessionalReceipt r = get(companyId, id);
        requireDraft(r);
        repository.delete(r);
    }

    // ─────────────────────────── ONAYLA / İPTAL ───────────────────────────

    @Transactional
    public ProfessionalReceipt approve(Long companyId, Long id, Long userId) {
        ProfessionalReceipt r = get(companyId, id);
        requireDraft(r);
        CashBankAccount bank = requireBank(companyId, r);

        PostingContext ctx = PostingContext.ofProfessionalReceipt(new PostingContext.ProfessionalReceiptPostingRequest(
                companyId, approvalEvent(r), r.getId(),
                r.getGrossAmount(), r.getVatAmount(), r.getWithholdingAmount(), r.getNetPayable(),
                bank.getAccountCode(), r.getReceiptDate(), userId, receiptLabel(r)));
        JournalEntry entry = journalPostingService.post(ctx);

        r.setJournalEntryId(entry.getId());
        r.setStatus("POSTED");
        cashBankAccountRepository.applyBalanceDelta(bank.getId(), r.getNetPayable().negate());
        return repository.save(r);
    }

    @Transactional
    public ProfessionalReceipt cancel(Long companyId, Long id, Long userId) {
        ProfessionalReceipt r = get(companyId, id);
        if (!"POSTED".equals(r.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca ONAYLANDI durumundaki bir makbuz iptal edilebilir");
        }
        CashBankAccount bank = requireBank(companyId, r);

        PostingContext ctx = PostingContext.ofProfessionalReceipt(new PostingContext.ProfessionalReceiptPostingRequest(
                companyId, cancellationEvent(r), r.getId(),
                r.getGrossAmount(), r.getVatAmount(), r.getWithholdingAmount(), r.getNetPayable(),
                bank.getAccountCode(), LocalDate.now(), userId, "İptal - " + receiptLabel(r)));
        JournalEntry rev = journalPostingService.post(ctx);

        r.setReversalEntryId(rev.getId());
        r.setStatus("CANCELLED");
        cashBankAccountRepository.applyBalanceDelta(bank.getId(), r.getNetPayable());
        return repository.save(r);
    }

    // ─────────────────────────── yardımcılar ───────────────────────────

    private void applyCalculations(Long companyId, ProfessionalReceipt r) {
        boolean smm = "SMM".equalsIgnoreCase(r.getReceiptType());
        r.setReceiptType(smm ? "SMM" : "MUSTAHSIL");
        if (r.getReceiptDate() == null) {
            r.setReceiptDate(LocalDate.now());
        }
        if (r.getGrossAmount() == null || r.getGrossAmount().signum() <= 0) {
            throw new BusinessRuleViolationException("Brüt tutar sıfırdan büyük olmalıdır");
        }
        if (r.getCashBankAccountId() == null) {
            throw new BusinessRuleViolationException("Ödemenin yapıldığı Kasa/Banka hesabı seçilmelidir");
        }
        requireBank(companyId, r);

        BigDecimal defaultWh = systemParameterService.getBigDecimal(companyId,
                smm ? "TAX_SMM_WITHHOLDING_RATE" : "TAX_MUSTAHSIL_WITHHOLDING_RATE",
                smm ? new BigDecimal("20") : new BigDecimal("2"));
        BigDecimal whRate = r.getWithholdingRate() != null && r.getWithholdingRate().signum() > 0
                ? r.getWithholdingRate() : defaultWh;
        r.setWithholdingRate(whRate);

        BigDecimal gross = r.getGrossAmount();
        BigDecimal withholding = gross.multiply(whRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal vatRate = smm ? (r.getVatRate() != null && r.getVatRate().signum() > 0 ? r.getVatRate() : new BigDecimal("20")) : BigDecimal.ZERO;
        BigDecimal vat = smm ? gross.multiply(vatRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        BigDecimal net = gross.add(vat).subtract(withholding);

        r.setWithholdingAmount(withholding);
        r.setVatRate(vatRate);
        r.setVatAmount(vat);
        r.setNetPayable(net);
    }

    private void assignReceiptNumberIfBlank(Long companyId, ProfessionalReceipt r) {
        if (r.getReceiptNumber() == null || r.getReceiptNumber().isBlank()) {
            boolean smm = "SMM".equals(r.getReceiptType());
            r.setReceiptNumber((smm ? "SMM-" : "MUS-") + documentNumberGenerator.generate(companyId,
                    com.serp.domain.parameter.NumeratorObjectType.PAYMENT, "ACCT_JOURNAL_NUMBERING_FORMAT", "REF",
                    "ACCT_JOURNAL"));
        }
        if (repository.existsByCompanyIdAndReceiptTypeAndReceiptNumber(companyId, r.getReceiptType(), r.getReceiptNumber())) {
            throw new BusinessRuleViolationException("Bu makbuz numarası zaten var: " + r.getReceiptNumber());
        }
    }

    private CashBankAccount requireBank(Long companyId, ProfessionalReceipt r) {
        return cashBankAccountRepository.findById(r.getCashBankAccountId())
                .filter(a -> companyId.equals(a.getCompanyId()))
                .orElseThrow(() -> new BusinessRuleViolationException("Kasa/Banka hesabı bulunamadı"));
    }

    private static void requireDraft(ProfessionalReceipt r) {
        if (!"DRAFT".equals(r.getStatus())) {
            throw new BusinessRuleViolationException("Bu işlem yalnızca TASLAK durumundaki makbuzda yapılabilir.");
        }
    }

    private static PostingEventType approvalEvent(ProfessionalReceipt r) {
        return "SMM".equals(r.getReceiptType())
                ? PostingEventType.PROFESSIONAL_RECEIPT_SMM_POSTED
                : PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED;
    }

    private static PostingEventType cancellationEvent(ProfessionalReceipt r) {
        return "SMM".equals(r.getReceiptType())
                ? PostingEventType.PROFESSIONAL_RECEIPT_SMM_CANCELLED
                : PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED;
    }

    private static String receiptLabel(ProfessionalReceipt r) {
        return ("SMM".equals(r.getReceiptType()) ? "e-SMM " : "e-Müstahsil ") + r.getReceiptNumber() + " - " + r.getPartyName();
    }
}
