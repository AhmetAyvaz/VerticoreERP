package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.accounting.PostingEventType;
import com.serp.service.FinanceJournalPostingService.Line;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Yıl sonu kapanışı kârı vergi karşılığıyla ayırır: 370.01 kredi = kâr × oran, 590.01 vergi sonrası kâr. */
@SpringBootTest
@Transactional
class FiscalYearTaxProvisionTest {

    private static final Long COMPANY = 1L;

    @Autowired FiscalYearService fiscalYearService;
    @Autowired FiscalYearClosingService fiscalYearClosingService;
    @Autowired FinanceJournalPostingService financeJournalPostingService;
    @Autowired SystemParameterService systemParameterService;

    @Test
    void closingSplitsProfitIntoTaxProvisionAndEquity() {
        int year = LocalDate.now().getYear() + 12;
        var fy = fiscalYearService.create(COMPANY, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        financeJournalPostingService.post(COMPANY, LocalDate.of(year, 3, 1), PostingEventType.CHECK_NOTE_ACCEPTED, 990101L, "test gelir", 1L,
                List.of(Line.debit("120.01", new BigDecimal("1000")), Line.credit("600.01", new BigDecimal("1000"))));

        BigDecimal rate = systemParameterService.getBigDecimal(COMPANY, "ACCT_CORPORATE_TAX_RATE", BigDecimal.ZERO);
        var result = fiscalYearClosingService.closeWithEntry(fy.getId(), COMPANY, 1L);
        JournalEntry entry = result.closingEntry();

        BigDecimal profit = result.netResult();
        BigDecimal tax = profit.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal debit = entry.getLines().stream().map(JournalEntryLine::getDebit).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(JournalEntryLine::getCredit).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(profit).isPositive();
        if (tax.signum() > 0) {
            assertThat(entry.getLines()).anyMatch(l -> "370.01".equals(l.getAccountCode()) && l.getCredit().compareTo(tax) == 0);
        }
        assertThat(entry.getLines()).anyMatch(l -> "590.01".equals(l.getAccountCode())
                && l.getCredit().compareTo(profit.subtract(tax)) == 0);
    }
}
