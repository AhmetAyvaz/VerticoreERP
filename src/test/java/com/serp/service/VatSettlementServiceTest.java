package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

/** Ay sonu KDV mahsubu: 391/191 kapanır, fark 360.02'ye gider; mahsup fişi beyanname raporunu değiştirmez ve ikinci kez yapılamaz. */
@SpringBootTest
@Transactional
class VatSettlementServiceTest {

    private static final Long COMPANY = 1L;

    @Autowired VatSettlementService vatSettlementService;
    @Autowired TaxDeclarationService taxDeclarationService;
    @Autowired FinanceJournalPostingService financeJournalPostingService;

    @Test
    void settle_closesVatAccounts_postsPayable_isBalanced_andDoesNotChangeReportOrRepeat() {
        // Gelecekteki boş bir ay: dev DB'deki gerçek hareketlerden bağımsız.
        LocalDate day = LocalDate.now().plusYears(3).withMonth(3).withDayOfMonth(10);
        financeJournalPostingService.post(COMPANY, day, PostingEventType.CHECK_NOTE_ACCEPTED, 990001L, "test satış", 1L,
                List.of(Line.debit("120.01", new BigDecimal("1200")), Line.credit("600.01", new BigDecimal("1000")),
                        Line.credit("391.20", new BigDecimal("200"))));
        financeJournalPostingService.post(COMPANY, day, PostingEventType.CHECK_NOTE_ACCEPTED, 990002L, "test alış", 1L,
                List.of(Line.debit("153.01", new BigDecimal("500")), Line.debit("191.20", new BigDecimal("100")),
                        Line.credit("320.01", new BigDecimal("600"))));

        JournalEntry settlement = vatSettlementService.settle(COMPANY, day.getYear(), day.getMonthValue(), 1L);

        BigDecimal debit = settlement.getLines().stream().map(JournalEntryLine::getDebit)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = settlement.getLines().stream().map(JournalEntryLine::getCredit)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo(credit);
        assertThat(settlement.getLines()).anySatisfy(l -> {
            assertThat(l.getAccountCode()).isEqualTo("360.02");
            assertThat(l.getCredit()).isEqualByComparingTo("100");
        });

        var report = taxDeclarationService.kdv1(COMPANY, day.getYear(), day.getMonthValue());
        assertThat(report.hesaplananTotal()).isEqualByComparingTo("200");
        assertThat(report.indirilecekTotal()).isEqualByComparingTo("100");
        assertThat(report.odenecekKdv()).isEqualByComparingTo("100");

        assertThatThrownBy(() -> vatSettlementService.settle(COMPANY, day.getYear(), day.getMonthValue(), 1L))
                .hasMessageContaining("zaten yapılmış");
    }
}
