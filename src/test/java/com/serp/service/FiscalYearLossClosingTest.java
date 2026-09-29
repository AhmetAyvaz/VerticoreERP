package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Yıl sonu kapanışı zararı 591.01'e aktarır, vergi karşılığı (370.01) ÜRETİLMEZ (bkz. FiscalYearTaxProvisionTest - kâr yolu). */
@SpringBootTest
@Transactional
class FiscalYearLossClosingTest {

    private static final Long COMPANY = 1L;

    @Autowired FiscalYearService fiscalYearService;
    @Autowired FiscalYearClosingService fiscalYearClosingService;
    @Autowired FinanceJournalPostingService financeJournalPostingService;

    @Test
    void closingTransfersLossToEquityWithoutTaxProvision() {
        int year = LocalDate.now().getYear() + 13;
        var fy = fiscalYearService.create(COMPANY, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        financeJournalPostingService.post(COMPANY, LocalDate.of(year, 3, 1), PostingEventType.CHECK_NOTE_ACCEPTED, 990102L, "test gider", 1L,
                List.of(Line.debit("770.01", new BigDecimal("1000")), Line.credit("102.01", new BigDecimal("1000"))));

        var result = fiscalYearClosingService.closeWithEntry(fy.getId(), COMPANY, 1L);
        JournalEntry entry = result.closingEntry();
        BigDecimal loss = result.netResult();

        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(loss).isNegative();
        assertThat(entry.getLines()).noneMatch(l -> "370.01".equals(l.getAccountCode()));
        assertThat(entry.getLines()).anyMatch(l -> "591.01".equals(l.getAccountCode())
                && l.getDebit() != null && l.getDebit().compareTo(loss.negate()) == 0);
    }
}
