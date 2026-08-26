package com.serp.service;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.JournalEntryType;
import com.serp.domain.accounting.JournalStatus;
import com.serp.engine.PostingContext;
import com.serp.engine.PostingRuleEngine;
import com.serp.engine.ResolvedPosting;
import com.serp.repository.JournalEntryRepository;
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

    public JournalPostingService(
            PostingRuleEngine postingRuleEngine,
            JournalEntryRepository journalEntryRepository,
            DocumentNumberingService documentNumberingService,
            DocumentSequenceService documentSequenceService,
            AccountingPeriodLockService accountingPeriodLockService) {
        this.postingRuleEngine = postingRuleEngine;
        this.journalEntryRepository = journalEntryRepository;
        this.documentNumberingService = documentNumberingService;
        this.documentSequenceService = documentSequenceService;
        this.accountingPeriodLockService = accountingPeriodLockService;
    }

    @Transactional
    public JournalEntry post(PostingContext context) {
        // bkz. ERP Sistem Bütünlüğü Denetimi bulgusu 1.2 - eskiden bu otomatik (fatura kaynaklı)
        // postalama akışı Mali Yıl/ACCT_LOCK_DATE kontrolünü HİÇ yapmıyordu; yalnızca manuel
        // Yevmiye Fişi ekranı korunuyordu. Artık kapanmış bir döneme fatura onaylanarak/GİB
        // onayı simüle edilerek de otomatik fiş postalanamaz - çağıran @Transactional işlem
        // (örn. SalesInvoiceService#confirmEfatura) bu istisnayla birlikte TAMAMEN rollback olur.
        accountingPeriodLockService.assertNotLocked(context.getCompanyId(), context.getEntryDate());

        ResolvedPosting resolvedPosting = postingRuleEngine
                .resolve(context)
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
            journalEntry.addLine(line);
        });

        return journalEntryRepository.save(journalEntry);
    }

    /** bkz. PHASE 3 (Muhasebe Altyapısı) - eskiden `countByCompanyId()+1` (yarış durumu, bkz.
     * DocumentSequenceService javadoc); artık atomik sayaç kullanılır. */
    private String nextEntryNumber(PostingContext context) {
        long sequence = documentSequenceService.next(context.getCompanyId(), "ACCT_JOURNAL");
        return documentNumberingService.generate(context.getCompanyId(), "ACCT_JOURNAL_NUMBERING_FORMAT", "YEV", sequence);
    }
}
