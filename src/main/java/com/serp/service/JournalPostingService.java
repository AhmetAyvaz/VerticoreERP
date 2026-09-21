package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.PostingWarningCollector;
import com.serp.engine.ResolvedPosting;
import com.serp.engine.dynamic.DynamicPostingEngine;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fatura/iade onaylandiginda posting_rules + posting_rule_lines'i okuyup
 * otomatik Yevmiye Kaydi ureten servis (bkz. serp-spec.md SS15 madde 3).
 *
 * <p>bkz. PROGRESS madde 114 (System Refactoring) bölüm 4 - "kural yoksa yevmiye kaydı
 * OTOMATİK OLUŞTURULMAZ, Toast uyarısı verilir": {@link #post(PostingContext)} eşleşen kural
 * yoksa HÂLÂ istisna fırlatır (fatura iptali/iade/bordro/stok sayımı/iç transfer akışları bu
 * garantiye dayanır); {@link #postOrWarn(PostingContext)} ise boş {@link Optional} döner -
 * çağıran (Fatura onayı, Tahsilat/Ödeme, Cari Mahsup) işlemi rollback ETMEDEN devam eder ve
 * kullanıcıya "bu olay için tanımlı bir yevmiye kayıt şablonu bulunamadı" uyarısını gösterir.
 */
@Service
public class JournalPostingService {

    private final PostingRuleEngine postingRuleEngine;
    private final DynamicPostingEngine dynamicPostingEngine;
    private final JournalEntryRepository journalEntryRepository;
    private final DocumentNumberGenerator documentNumberGenerator;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final ExchangeRateService exchangeRateService;
    private final JournalVoucherTypeResolver journalVoucherTypeResolver;
    private final SystemParameterService systemParameterService;
    private final ResilientJournalNumberService resilientJournalNumberService;

    public JournalPostingService(
            PostingRuleEngine postingRuleEngine,
            DynamicPostingEngine dynamicPostingEngine,
            JournalEntryRepository journalEntryRepository,
            DocumentNumberGenerator documentNumberGenerator,
            AccountingPeriodLockService accountingPeriodLockService,
            ExchangeRateService exchangeRateService,
            JournalVoucherTypeResolver journalVoucherTypeResolver,
            SystemParameterService systemParameterService,
            ResilientJournalNumberService resilientJournalNumberService) {
        this.systemParameterService = systemParameterService;
        this.postingRuleEngine = postingRuleEngine;
        this.dynamicPostingEngine = dynamicPostingEngine;
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberGenerator = documentNumberGenerator;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.exchangeRateService = exchangeRateService;
        this.journalVoucherTypeResolver = journalVoucherTypeResolver;
        this.resilientJournalNumberService = resilientJournalNumberService;
    }

    /** bkz. sınıf yorumu - eşleşen aktif kural yoksa {@link IllegalStateException}. */
    @Transactional
    public JournalEntry post(PostingContext context) {
        return postOrWarn(context)
                .orElseThrow(() -> new IllegalStateException(
                        "'" + context.getEventType() + "' olayi icin eslesen aktif bir posting_rule bulunamadi "
                                + "(company " + context.getCompanyId() + ")"));
    }

    /** bkz. sınıf yorumu - eşleşen aktif kural yoksa boş {@link Optional} (istisna FIRLATILMAZ). */
    @Transactional
    public Optional<JournalEntry> postOrWarn(PostingContext context) {
        // İptal (ters kayıt) olayı: orijinal fişin hesaplarını BİREBİR ters çevirir (bir hesap tanımı arada
        // değişse bile orijinal ve ters kayıt aynı hesaplara düşer - e-Defter/mizan tutarlılığı).
        Optional<JournalEntry> mirrored = tryMirrorReversal(context);
        if (mirrored.isPresent()) {
            return mirrored;
        }
        // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu 1.2 - kapanmış döneme otomatik fiş postalanamaz.
        accountingPeriodLockService.assertNotLocked(context.getCompanyId(), context.getEntryDate());

        // bkz. AUDIT_REPORT.md bulgu 1.1 - TRY dışı belgelerde tutarlar kural motoruna GEÇMEDEN
        // ÖNCE o belgenin tarihindeki TCMB satış kuruyla TL karşılığına çevrilir.
        boolean isForeignCurrency = context.getCurrency() != null && !"TRY".equalsIgnoreCase(context.getCurrency());
        // bkz. PROGRESS madde 131 (test.md LOGIC-06) - kur tarihi: storno fişlerinde orijinal
        // belge tarihi (fxRateDate), diğerlerinde fiş tarihi (entryDate).
        BigDecimal exchangeRate = isForeignCurrency
                ? exchangeRateService.sellingRateInTry(context.getCompanyId(), context.getCurrency(), context.effectiveFxRateDate())
                : null;
        PostingContext effectiveContext = isForeignCurrency
                ? context.toBuilder()
                        .netTotal(convert(context.getNetTotal(), exchangeRate))
                        .vatTotal(convert(context.getVatTotal(), exchangeRate))
                        .grandTotal(convert(context.getGrandTotal(), exchangeRate))
                        .costTotal(convert(context.getCostTotal(), exchangeRate))
                        .specialTaxTotal(convert(context.getSpecialTaxTotal(), exchangeRate))
                        .accommodationTaxTotal(convert(context.getAccommodationTaxTotal(), exchangeRate))
                        // bkz. PROGRESS madde 115 QA (FINDING-26) - VatRateAccountRouter kırılım
                        // tutarlarını da TRY üzerinden çalıştırabilsin diye burada çevrilir.
                        .vatBreakdown(convertBreakdown(context.getVatBreakdown(), exchangeRate))
                        .build()
                : context;

        // bkz. PROGRESS madde 241 FAZ 4 - kademeli geçiş anahtarı: `DynamicPostingEngine` bu olay
        // tipi için bir blueprint'e sahipse (bkz. `PostingBlueprintRegistry`) ONU kullanır - TÜM
        // olay aileleri gölge karşılaştırma testleriyle eski motorla birebir eşleştiği kanıtlandı.
        // Henüz taşınmamış/kaydedilmemiş bir olay tipi için `componentsFor` `null` döner,
        // `DynamicPostingEngine#resolve` boş `Optional` döner, bu da BURADA eski `PostingRuleEngine`'e
        // düşülmesine yol açar - geri dönüşü kolay, olay-bazlı, birbirinden bağımsız bir geçiş.
        Optional<ResolvedPosting> resolvedPosting = dynamicPostingEngine.resolve(effectiveContext);
        if (resolvedPosting.isEmpty()) {
            resolvedPosting = postingRuleEngine.resolve(effectiveContext);
        }
        // bkz. PROGRESS madde 241 sonrası UX denetimi - VatRateAccountRouter/SpecialTaxAccountRouter
        // resolve() SIRASINDA bir hesap eşleştirmesi eksik/bozuk bulup FORMÜL tabanlı bir hesaba
        // (ör. 600.01) sessizce düştüyse, bunu burada topluyoruz (bkz. PostingWarningCollector) -
        // her resolve() çağrısından HEMEN sonra drain edilir ki aynı thread'de art arda postalanan
        // BAŞKA bir belgenin (ör. SalesInvoiceService'in ana fatura + COGS + ÖTV ayrı postOrWarn
        // çağrıları) uyarılarıyla KARIŞMASIN.
        List<String> fallbackWarnings = PostingWarningCollector.drainAndClear();
        if (resolvedPosting.isEmpty()) {
            return Optional.empty();
        }

        // bkz. PROGRESS madde 131 (test.md LOGIC-12) - tüm satırları 0 tutarlı bir fiş
        // (ör. %100 iskontolu / grandTotal=0 fatura) yalnız ACCT_ALLOW_ZERO_AMOUNT_JOURNAL=true ise
        // üretilir; false ise defter kirlenmez, boş Optional döner.
        boolean allZero = resolvedPosting.get().lines().stream()
                .allMatch(l -> l.amount() == null || l.amount().signum() == 0);
        if (allZero && !systemParameterService.getBoolean(
                context.getCompanyId(), "ACCT_ALLOW_ZERO_AMOUNT_JOURNAL", true)) {
            return Optional.empty();
        }

        JournalEntry journalEntry = new JournalEntry();
        journalEntry.setCompanyId(context.getCompanyId());
        journalEntry.setEntryNumber(nextEntryNumber(context));
        journalEntry.setEntryDate(context.getEntryDate());
        journalEntry.setEntryType(JournalEntryType.OTOMATIK);
        journalEntry.setSourceEvent(context.getEventType());
        journalEntry.setSourceDocumentId(context.getSourceDocumentId());
        journalEntry.setDescription(withFallbackWarnings(context.getDescription(), fallbackWarnings));
        journalEntry.setCreatedBy(context.getCreatedBy());
        journalEntry.setCreatedAt(java.time.LocalDateTime.now());
        journalEntry.setStatus(JournalStatus.POSTED);

        resolvedPosting.get().lines().forEach(resolvedLine -> {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(resolvedLine.accountCode());
            if (resolvedLine.side() == com.serp.domain.accounting.PostingSide.DEBIT) {
                line.setDebit(resolvedLine.amount());
            } else {
                line.setCredit(resolvedLine.amount());
            }
            if (isForeignCurrency && resolvedLine.amount().signum() != 0) {
                line.setOriginalCurrency(context.getCurrency().toUpperCase());
                line.setOriginalAmount(resolvedLine.amount().divide(exchangeRate, 2, RoundingMode.HALF_UP));
                line.setExchangeRate(exchangeRate);
            }
            // bkz. AUDIT_REPORT.md v5 - Muavin Defter party filtresi: 120/320 satırlarına party damgala.
            if (context.getPartyId() != null && resolvedLine.accountCode() != null
                    && (resolvedLine.accountCode().startsWith("120") || resolvedLine.accountCode().startsWith("320"))) {
                line.setPartyType(context.getPartyType());
                line.setPartyId(context.getPartyId());
            }
            journalEntry.addLine(line);
        });

        // bkz. PROGRESS madde 114 bölüm 5 - VUK 225 Fiş Tipi (Smart Routing): 100 KASA hesabının
        // Borç/Alacak konumuna göre TAHSIL/TEDIYE/MAHSUP.
        journalEntry.setVoucherType(journalVoucherTypeResolver.resolve(journalEntry.getLines()));

        return Optional.of(journalEntryRepository.save(journalEntry));
    }

    /** İptal olayı → orijinal (onay/tahakkuk) olaylar. Yalnızca bu çiftler aynalanır. */
    private static final java.util.Map<com.serp.domain.accounting.PostingEventType, List<com.serp.domain.accounting.PostingEventType>>
            REVERSAL_ORIGINALS = java.util.Map.ofEntries(
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_SCRAP_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_SCRAP_APPROVED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_SURPLUS_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_SURPLUS_APPROVED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_OPENING_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.STOCK_VOUCHER_OPENING_APPROVED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.SALES_INVOICE_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.SALES_INVOICE_APPROVED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.PURCHASE_INVOICE_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.PURCHASE_INVOICE_APPROVED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.COGS_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.COGS_POSTED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.PROMO_GIFT_COGS_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.PROMO_GIFT_COGS_POSTED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.SPECIAL_TAX_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.SPECIAL_TAX_POSTED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED)),
                    java.util.Map.entry(com.serp.domain.accounting.PostingEventType.PROFESSIONAL_RECEIPT_SMM_CANCELLED,
                            List.of(com.serp.domain.accounting.PostingEventType.PROFESSIONAL_RECEIPT_SMM_POSTED)));

    /**
     * Muhasebe Hesap Tanımları / e-Defter uyumu: bir iptal olayı, o belgenin henüz ters çevrilmemiş orijinal
     * yevmiye fişini bulup BİREBİR ters çevirir (borç ↔ alacak, aynı hesaplar/tutarlar/cari/döviz damgası). Böylece
     * arada bir rol/bağlantı değişse de orijinal ve ters kayıt aynı hesaplara düşer ve bakiye kapanır. Orijinal
     * bulunamazsa (ör. belge yevmiye üretmeden onaylanmış) boş döner ve normal motor akışı sürer.
     * "Henüz ters çevrilmemiş" = (belgenin orijinal fiş sayısı) &gt; (aynı iptal olayındaki fiş sayısı); onay-iptal-onay-iptal
     * döngülerinde n. iptal n. orijinali ters çevirir (eski, izlenmeyen iptal kayıtlarıyla da uyumlu).
     */
    private Optional<JournalEntry> tryMirrorReversal(PostingContext context) {
        List<com.serp.domain.accounting.PostingEventType> originalEvents = REVERSAL_ORIGINALS.get(context.getEventType());
        if (originalEvents == null || context.getSourceDocumentId() == null) {
            return Optional.empty();
        }
        List<JournalEntry> originals = journalEntryRepository
                .findByCompanyIdAndSourceDocumentIdAndSourceEventInOrderByIdAsc(
                        context.getCompanyId(), context.getSourceDocumentId(), originalEvents)
                .stream().filter(e -> !Boolean.TRUE.equals(e.getIsDeleted())).toList();
        long alreadyReversed = journalEntryRepository.countByCompanyIdAndSourceDocumentIdAndSourceEvent(
                context.getCompanyId(), context.getSourceDocumentId(), context.getEventType());
        if (originals.size() <= alreadyReversed) {
            return Optional.empty();
        }
        JournalEntry original = originals.get((int) alreadyReversed);
        accountingPeriodLockService.assertNotLocked(context.getCompanyId(), context.getEntryDate());

        JournalEntry reversal = new JournalEntry();
        reversal.setCompanyId(context.getCompanyId());
        reversal.setEntryNumber(nextEntryNumber(context));
        reversal.setEntryDate(context.getEntryDate());
        reversal.setEntryType(JournalEntryType.OTOMATIK);
        reversal.setSourceEvent(context.getEventType());
        reversal.setSourceDocumentId(context.getSourceDocumentId());
        reversal.setDescription(context.getDescription());
        reversal.setCreatedBy(context.getCreatedBy());
        reversal.setCreatedAt(java.time.LocalDateTime.now());
        reversal.setStatus(JournalStatus.POSTED);
        reversal.setReversalOfEntryId(original.getId());
        for (JournalEntryLine src : original.getLines()) {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(src.getAccountCode());
            line.setDebit(src.getCredit() == null ? BigDecimal.ZERO : src.getCredit());
            line.setCredit(src.getDebit() == null ? BigDecimal.ZERO : src.getDebit());
            line.setPartyType(src.getPartyType());
            line.setPartyId(src.getPartyId());
            line.setOriginalCurrency(src.getOriginalCurrency());
            line.setOriginalAmount(src.getOriginalAmount());
            line.setExchangeRate(src.getExchangeRate());
            reversal.addLine(line);
        }
        reversal.setVoucherType(journalVoucherTypeResolver.resolve(reversal.getLines()));
        return Optional.of(journalEntryRepository.save(reversal));
    }

    /** bkz. {@link PostingWarningCollector} sınıf yorumu - toplanan uyarılar (varsa) fişin
     * açıklamasına ⚠ önekiyle eklenir; bu, ayrı bir toast/DTO alanı GEREKTİRMEDEN (yaklaşık 20
     * çağıran servisin HİÇBİRİ değişmeden) uyarıyı fişin kendisinde KALICI ve Yevmiye Defteri'nde
     * her zaman görünür kılar - bir toast'ın aksine kullanıcı kapatıp unutamaz. */
    private static String withFallbackWarnings(String description, List<String> fallbackWarnings) {
        if (fallbackWarnings.isEmpty()) {
            return description;
        }
        StringBuilder sb = new StringBuilder(description == null ? "" : description);
        for (String warning : fallbackWarnings) {
            sb.append(" ⚠ ").append(warning);
        }
        return sb.toString();
    }

    private static BigDecimal convert(BigDecimal amount, BigDecimal rate) {
        return amount == null ? null : amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    private static java.util.List<com.serp.engine.VatBreakdownLine> convertBreakdown(
            java.util.List<com.serp.engine.VatBreakdownLine> breakdown, BigDecimal rate) {
        if (breakdown == null || breakdown.isEmpty()) {
            return java.util.List.of();
        }
        return breakdown.stream()
                .map(e -> new com.serp.engine.VatBreakdownLine(
                        e.vatRatePercent(),
                        convert(e.netAmount(), rate),
                        convert(e.vatAmount(), rate),
                        convert(e.costAmount(), rate)))
                .toList();
    }

    /** bkz. PHASE 3 (Muhasebe Altyapısı) - atomik sayaç.
     * bkz. test.md KAT-MUHASEBE-16 - {@link ResilientJournalNumberService} numara üretmeden önce
     * sayaç tabanını gerçek maksimuma çeker (drift onarımı). */
    private String nextEntryNumber(PostingContext context) {
        return resilientJournalNumberService.next(context.getCompanyId());
    }
}
