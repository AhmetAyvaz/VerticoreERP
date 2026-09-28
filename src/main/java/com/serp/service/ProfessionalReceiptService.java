package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.PostingEventType;
import com.serp.domain.finance.CashBankAccount;
import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.engine.PostingContext;
import com.serp.repository.IncomeTaxWithholdingCodeRepository;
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
    private final IncomeTaxWithholdingCodeRepository incomeTaxWithholdingCodeRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final com.serp.repository.CompanyRepository companyRepository;
    private final com.serp.service.einvoice.UblXmlBuilder ublXmlBuilder;
    private final com.serp.service.einvoice.EInvoiceIntegratorClient eInvoiceIntegratorClient;
    private final com.serp.service.edocument.EDocumentDetailService eDocumentDetailService;

    public ProfessionalReceiptService(ProfessionalReceiptRepository repository,
            CashBankAccountRepository cashBankAccountRepository,
            JournalPostingService journalPostingService,
            IncomeTaxWithholdingCodeRepository incomeTaxWithholdingCodeRepository,
            DocumentNumberGenerator documentNumberGenerator,
            com.serp.repository.CompanyRepository companyRepository,
            com.serp.service.einvoice.UblXmlBuilder ublXmlBuilder,
            com.serp.service.einvoice.EInvoiceIntegratorClient eInvoiceIntegratorClient,
            com.serp.service.edocument.EDocumentDetailService eDocumentDetailService) {
        this.repository = repository;
        this.cashBankAccountRepository = cashBankAccountRepository;
        this.journalPostingService = journalPostingService;
        this.incomeTaxWithholdingCodeRepository = incomeTaxWithholdingCodeRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.companyRepository = companyRepository;
        this.ublXmlBuilder = ublXmlBuilder;
        this.eInvoiceIntegratorClient = eInvoiceIntegratorClient;
        this.eDocumentDetailService = eDocumentDetailService;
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
        if (!"NONE".equals(r.getEdocumentStatus())) {
            r.setEdocumentStatus("CANCELLED");
        }
        cashBankAccountRepository.applyBalanceDelta(bank.getId(), r.getNetPayable());
        return repository.save(r);
    }

    // ─────────────────────────── e-BELGE (GİB) YAŞAM DÖNGÜSÜ ───────────────────────────

    private static final com.serp.domain.edocument.EDocumentType SMM_TYPE = com.serp.domain.edocument.EDocumentType.E_SMM;
    private static final com.serp.domain.edocument.EDocumentType MSM_TYPE = com.serp.domain.edocument.EDocumentType.E_MUSTAHSIL;

    private static com.serp.domain.edocument.EDocumentType edocType(ProfessionalReceipt r) {
        return "SMM".equals(r.getReceiptType()) ? SMM_TYPE : MSM_TYPE;
    }

    /** bkz. "Tüm e-Dönüşüm Modülleri" 2.B - "GİB'e Gönder": ONAYLANDI (status POSTED, edocument NONE)
     * → ETTN üretilir, UBL-TR üretilip Uyumsoft/entegratöre gönderilir → CEVAP BEKLENIYOR (PENDING). */
    @Transactional
    public ProfessionalReceipt sendToGib(Long companyId, Long id, Long userId) {
        ProfessionalReceipt r = get(companyId, id);
        if (!"POSTED".equals(r.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca ONAYLANDI durumundaki makbuz GİB'e gönderilebilir.");
        }
        if (!"NONE".equals(r.getEdocumentStatus()) && !"REJECTED".equals(r.getEdocumentStatus())) {
            throw new BusinessRuleViolationException(
                    "Bu makbuz zaten GİB sürecinde (" + r.getEdocumentStatus() + ").");
        }
        boolean smm = "SMM".equals(r.getReceiptType());
        String ettn = r.getEttn() != null && !r.getEttn().isBlank()
                ? r.getEttn() : com.serp.service.einvoice.UblXmlBuilder.newUuid();

        com.serp.domain.company.Company company = companyRepository.findById(companyId).orElse(null);
        var seller = company == null
                ? new com.serp.service.einvoice.UblXmlBuilder.Party(null, null, null, null)
                : new com.serp.service.einvoice.UblXmlBuilder.Party(
                        company.getTaxNumber(), company.getName(), company.getTaxOffice(), company.getAddress(),
                        // bkz. madde 159 (V165) - öncesinde hardcoded "Türkiye" idi.
                        company.getCountry(), company.getCity(), company.getDistrict(), company.getPostalCode(),
                        company.getPhone(), company.getFax(), company.getEmail(), company.getWebsite());
        var party = new com.serp.service.einvoice.UblXmlBuilder.Party(
                r.getPartyTckn(), r.getPartyName(), null, null);

        // bkz. PROGRESS madde 153 (Faz 2) — Uyumsoft GİB reddi: "makbuz numarası daha önce
        // kullanılmış". Test portalı hesabı (VKN 9000068418) PAYLAŞIMLIDIR; sıralı düşük makbuz
        // no'ları ("SMM2026000000019") başka test kullanıcılarınca yakılmış olur. Bu yüzden 16
        // haneli GİB belge no'sunun 9 haneli sıra bloğu ETTN (UUID) türevidir → makbuz başına
        // KARARLI (yeniden gönderimde aynı), ama pratikte küresel BENZERSİZ.
        String seq = new java.math.BigInteger(ettn.replace("-", ""), 16)
                .mod(java.math.BigInteger.valueOf(1_000_000_000L)).toString();
        String gibDocId = (smm ? "SMM" : "MUS") + r.getReceiptDate().getYear()
                + "0".repeat(Math.max(0, 9 - seq.length())) + seq;

        String xml = ublXmlBuilder.buildProfessionalReceiptXml(gibDocId, ettn, r.getReceiptDate(), smm,
                seller, party, r.getDescription(),
                r.getGrossAmount(), r.getVatRate(), r.getVatAmount(), r.getWithholdingAmount(), r.getNetPayable());

        String profile = smm ? "SERBESTMESLEKMAKBUZU" : "MUSTAHSILMAKBUZU";
        var kind = smm ? com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind.E_SMM
                : com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind.E_MUSTAHSIL;
        var result = eInvoiceIntegratorClient.send(companyId, kind, profile, xml);

        r.setEttn(ettn);
        r.setProfileType(profile);
        r.setEdocumentSentAt(java.time.LocalDateTime.now());
        if (result.success()) {
            r.setEdocumentStatus("PENDING");
            r.setEdocumentError(null);
        } else {
            r.setEdocumentError(result.errorMessage());
        }
        eDocumentDetailService.recordSend(companyId, edocType(r), r.getId(), profile,
                eInvoiceIntegratorClient.activeProviderCode(companyId), ettn, xml, result);
        return repository.save(r);
    }

    /** bkz. "Tüm e-Dönüşüm Modülleri" 2.B - "Durum Sorgula": GİB kodu → KESİNLEŞTİ / REDDEDİLDİ. */
    @Transactional
    public ProfessionalReceipt sorgula(Long companyId, Long id) {
        ProfessionalReceipt r = get(companyId, id);
        if (!"PENDING".equals(r.getEdocumentStatus())) {
            throw new BusinessRuleViolationException("Yalnızca CEVAP BEKLENIYOR durumundaki makbuz sorgulanabilir.");
        }
        var kind = "SMM".equals(r.getReceiptType())
                ? com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind.E_SMM
                : com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind.E_MUSTAHSIL;
        String queryId = eDocumentDetailService.queryIdentifier(companyId, edocType(r), id, r.getEttn());
        var result = eInvoiceIntegratorClient.query(companyId, kind, queryId);
        if (!result.success()) {
            throw new BusinessRuleViolationException("Makbuz sorgulanamadı: " + result.errorMessage());
        }
        eDocumentDetailService.recordQuery(companyId, edocType(r), id, result);
        switch (result.status()) {
            case "ACCEPTED" -> {
                r.setEdocumentStatus("CONFIRMED");
                r.setEdocumentError(null);
                eDocumentDetailService.attachOfficialOutput(companyId, edocType(r), id,
                        eInvoiceIntegratorClient.fetchOfficialOutput(companyId, kind, queryId));
            }
            case "REJECTED" -> {
                r.setEdocumentStatus("REJECTED");
                r.setEdocumentError(result.rawMessage() != null ? result.rawMessage() : "GİB reddetti.");
            }
            default -> { /* PENDING - değişiklik yok */ }
        }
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

        BigDecimal whRate = r.getWithholdingRate() != null && r.getWithholdingRate().signum() > 0
                ? r.getWithholdingRate()
                : incomeTaxWithholdingCodeRepository
                        .findFirstByCompanyIdAndReceiptTypeAndIsActiveTrue(companyId, smm ? "SMM" : "MUSTAHSIL")
                        .orElseThrow(() -> new BusinessRuleViolationException("Stopaj oranı girilmedi ve bu makbuz türü için varsayılan stopaj kodu tanımlı değil (Muhasebe > Kurulum > Vergi Kodları)."))
                        .getRatePercent();
        r.setWithholdingRate(whRate);

        BigDecimal gross = r.getGrossAmount();
        BigDecimal withholding = gross.multiply(whRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (smm && r.getVatRate() == null) {
            throw new BusinessRuleViolationException("Serbest meslek makbuzunda KDV oranı seçilmelidir (KDV yoksa %0).");
        }
        BigDecimal vatRate = smm ? r.getVatRate() : BigDecimal.ZERO;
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
