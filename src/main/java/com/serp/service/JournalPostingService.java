package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ResolvedPosting;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fatura/iade onaylandiginda posting_rules + posting_rule_lines'i okuyup
 * otomatik Yevmiye Kaydi ureten servis (bkz. serp-spec.md SS15 madde 3).
 */
@Service
public class JournalPostingService {

    private final PostingRuleEngine postingRuleEngine;
    private final JournalEntryRepository journalEntryRepository;
    private final DocumentNumberingService documentNumberingService;
    private final DocumentSequenceService documentSequenceService;
    private final AccountingPeriodLockService accountingPeriodLockService;
    private final ExchangeRateService exchangeRateService;

    public JournalPostingService(
            PostingRuleEngine postingRuleEngine,
            JournalEntryRepository journalEntryRepository,
            DocumentNumberingService documentNumberingService,
            DocumentSequenceService documentSequenceService,
            AccountingPeriodLockService accountingPeriodLockService,
            ExchangeRateService exchangeRateService) {
        this.postingRuleEngine = postingRuleEngine;
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberingService = documentNumberingService;
        this.documentSequenceService = documentSequenceService;
        this.accountingPeriodLockService = accountingPeriodLockService;
        this.exchangeRateService = exchangeRateService;
    }

    @Transactional
    public JournalEntry post(PostingContext context) {
        // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu 1.2 - eskiden bu otomatik (fatura kaynaklı)
        // postalama akışı Mali Yıl/ACCT_LOCK_DATE kontrolünü HİÇ yapmıyordu; yalnızca manuel
        // Yevmiye Fişi ekranı korunuyordu. Artık kapanmış bir döneme fatura onaylanarak/GİB
        // onayı simüle edilerek de otomatik fiş postalanamaz - çağıran @Transactional işlem
        // (örn. SalesInvoiceService#confirmEfatura) bu istisnayla birlikte TAMAMEN rollback olur.
        accountingPeriodLockService.assertNotLocked(context.getCompanyId(), context.getEntryDate());

        // bkz. AUDIT_REPORT.md bulgu 1.1 - "Döviz Kuru, Otomatik Yevmiye Postalamasında HİÇ
        // Uygulanmıyor": kaynak belge (fatura vb.) TRY dışında bir para biriminde ise, kural
        // motoruna GEÇMEDEN ÖNCE net/vat/grand/cost tutarları o belgenin TARİHİNDEKİ TCMB satış
        // kuruyla TL karşılığına çevrilir - 120/320/600/391 vb. hesaplara ARTIK yanlış "ham"
        // döviz rakamı değil, doğru TL tutarı yazılır. `exchangeRate=null` (TRY/tanımsız),
        // eski davranışla TAM geriye dönük uyumludur (çevrim atlanır).
        boolean isForeignCurrency = context.getCurrency() != null && !"TRY".equalsIgnoreCase(context.getCurrency());
        BigDecimal exchangeRate = isForeignCurrency
                ? exchangeRateService.sellingRateInTry(context.getCurrency(), context.getEntryDate())
                : null;
        PostingContext effectiveContext = isForeignCurrency
                ? context.toBuilder()
                        .netTotal(convert(context.getNetTotal(), exchangeRate))
                        .vatTotal(convert(context.getVatTotal(), exchangeRate))
                        .grandTotal(convert(context.getGrandTotal(), exchangeRate))
                        .costTotal(convert(context.getCostTotal(), exchangeRate))
                        .build()
                : context;

        ResolvedPosting resolvedPosting = postingRuleEngine
                .resolve(effectiveContext)
                .orElseThrow(() -> new IllegalStateException(
                        "'" + context.getEventType() + "' olayi icin eslesen aktif bir posting_rule bulunamadi "
                                + "(company " + context.getCompanyId() + ")"));

        JournalEntry journalEntry = new JournalEntry();
        journalEntry.setCompanyId(context.getCompanyId());
        journalEntry.setEntryNumber(nextEntryNumber(context));
        journalEntry.setEntryDate(context.getEntryDate());
        journalEntry.setEntryType(JournalEntryType.OTOMATIK);
        journalEntry.setSourceEvent(context.getEventType());
        journalEntry.setSourceDocumentId(context.getSourceDocumentId());
        journalEntry.setDescription(context.getDescription());
        journalEntry.setCreatedBy(context.getCreatedBy());
        journalEntry.setCreatedAt(java.time.LocalDateTime.now());
        // bkz. PHASE 1 (Muhasebe Altyapısı) - varsayılan değerle ZATEN aynı ('POSTED'), ama
        // OTOMATIK fişlerin DAİMA doğrudan kesinleşmiş olarak üretilmesi niyetini kodda açıkça
        // belgelemek için burada da bilinçli olarak set edilir (bkz. JournalStatus javadoc).
        journalEntry.setStatus(JournalStatus.POSTED);

        resolvedPosting.lines().forEach(resolvedLine -> {
            JournalEntryLine line = new JournalEntryLine();
            line.setAccountCode(resolvedLine.accountCode());
            if (resolvedLine.side() == com.serp.domain.accounting.PostingSide.DEBIT) {
                line.setDebit(resolvedLine.amount());
            } else {
                line.setCredit(resolvedLine.amount());
            }
            // bkz. AUDIT_REPORT.md bulgu 1.1 - "para biriminin satırlara getirilmesi": TL'ye
            // çevrilmiş her satırın ORİJİNAL döviz tutarı + kullanılan kur, izlenebilirlik için
            // ayrıca saklanır (debit/credit alanları HER ZAMAN TL kalır, raporlar etkilenmez).
            if (isForeignCurrency && resolvedLine.amount().signum() != 0) {
                line.setOriginalCurrency(context.getCurrency().toUpperCase());
                line.setOriginalAmount(resolvedLine.amount().divide(exchangeRate, 2, RoundingMode.HALF_UP));
                line.setExchangeRate(exchangeRate);
            }
            // bkz. AUDIT_REPORT.md v5 - "Muavin Defter" party filtresi (bkz. AccountingReportController
            // #ledger) eskiden yalnızca FinanceJournalPostingService (Tahsilat/Ödeme/Çek-Senet)
            // kaynaklı satırlarda çalışıyordu; asıl 120/320 hacminin kaynağı olan Fatura/Bordro/vb.
            // (BU servis) satırlarına partyType/partyId HİÇ yazılmıyordu. `JournalEntryController#
            // applyLines`in (manuel fiş) KENDİ hesap-kodu-önekine-bakma deseniyle AYNI mantık.
            if (context.getPartyId() != null && resolvedLine.accountCode() != null
                    && (resolvedLine.accountCode().startsWith("120") || resolvedLine.accountCode().startsWith("320"))) {
                line.setPartyType(context.getPartyType());
                line.setPartyId(context.getPartyId());
            }
            journalEntry.addLine(line);
        });

        return journalEntryRepository.save(journalEntry);
    }

    private static BigDecimal convert(BigDecimal amount, BigDecimal rate) {
        return amount == null ? null : amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** bkz. PHASE 3 (Muhasebe Altyapısı) - eskiden `countByCompanyId()+1` (yarış durumu, bkz.
     * DocumentSequenceService javadoc); artık atomik sayaç kullanılır. */
    private String nextEntryNumber(PostingContext context) {
        long sequence = documentSequenceService.next(context.getCompanyId(), "ACCT_JOURNAL");
        return documentNumberingService.generate(context.getCompanyId(), "ACCT_JOURNAL_NUMBERING_FORMAT", "YEV", sequence);
    }
}
