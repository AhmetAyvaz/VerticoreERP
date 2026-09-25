package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.FxRevaluationLine;
import com.serp.domain.accounting.FxRevaluationRun;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.JournalEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-MIZAN-004]) - Dönem Sonu Kur Değerleme: açık dövizli
 * satış faturası değerleme günü kuruyla yeniden değerlenir, fark 646/656'ya dengeli yansır.
 */
@SpringBootTest
@Transactional
class Madde132FxRevaluationTest {

    private static final Long COMPANY = 1L;
    private static final LocalDate INVOICE_DATE = LocalDate.of(2026, 8, 14);
    private static final LocalDate VALUATION_DATE = LocalDate.of(2026, 8, 24);

    @Autowired FxRevaluationService fxRevaluationService;
    @Autowired ExchangeRateService exchangeRateService;
    @Autowired com.serp.repository.ExchangeRateRepository exchangeRateRepository;
    @Autowired InvoiceRepository invoiceRepository;
    @Autowired JournalEntryRepository journalEntryRepository;

    private long seq = System.nanoTime() % 100000;

    /** Kur tablosu TCMB işinden dolar (yalnız yakın tarihler); test tarihinden önce kur yoksa testin kendi kuru eklenir (transaction geri alınır). */
    private void ensureUsdRate() {
        try {
            exchangeRateService.buyingRateInTry(COMPANY, "USD", VALUATION_DATE);
        } catch (IllegalStateException noRate) {
            com.serp.domain.report.ExchangeRate r = new com.serp.domain.report.ExchangeRate();
            r.setCurrencyCode("USD");
            r.setRateDate(INVOICE_DATE.minusDays(4));
            r.setBuyingRate(new BigDecimal("41.2000"));
            r.setSellingRate(new BigDecimal("41.3000"));
            exchangeRateRepository.save(r);
        }
    }

    @Test
    void openForeignInvoice_isRevalued_andJournalBalances() {
        ensureUsdRate();
        BigDecimal bookedRate = new BigDecimal("30.000000");
        BigDecimal valuationRate = exchangeRateService.buyingRateInTry(COMPANY, "USD", VALUATION_DATE);

        Invoice inv = new Invoice();
        inv.setCompanyId(COMPANY);
        inv.setInvoiceNumber("FX-" + (seq++));
        inv.setInvoiceDate(INVOICE_DATE);
        inv.setStatus(DocumentStatus.APPROVED);
        inv.setPaymentType(PaymentType.CREDIT);
        inv.setCurrency("USD");
        inv.setExchangeRate(bookedRate);
        inv.setNetTotal(new BigDecimal("1000.00"));
        inv.setVatTotal(BigDecimal.ZERO);
        inv.setGrandTotal(new BigDecimal("1000.00"));
        inv.setPaymentStatus("ACIK");
        inv.setRemainingBalance(new BigDecimal("1000.00"));
        invoiceRepository.save(inv);

        List<FxRevaluationLine> preview = fxRevaluationService.preview(COMPANY, VALUATION_DATE);
        FxRevaluationLine mine = preview.stream().filter(l -> inv.getId().equals(l.getReferenceId())).findFirst().orElseThrow();

        BigDecimal expectedDiff = new BigDecimal("1000.00").multiply(valuationRate).setScale(2, RoundingMode.HALF_UP)
                .subtract(new BigDecimal("1000.00").multiply(bookedRate).setScale(2, RoundingMode.HALF_UP));
        assertThat(mine.getScope()).isEqualTo("AR");
        assertThat(mine.getPartyAccount()).isEqualTo("120.01");
        assertThat(mine.getDifference()).isEqualByComparingTo(expectedDiff);
        assertThat(mine.getIsGain()).isEqualTo(expectedDiff.signum() > 0);

        FxRevaluationRun run = fxRevaluationService.create(COMPANY, VALUATION_DATE, 1L);
        FxRevaluationRun posted = fxRevaluationService.post(COMPANY, run.getId(), 1L);
        assertThat(posted.getStatus()).isEqualTo("POSTED");

        List<JournalEntry> entries = journalEntryRepository.findAll().stream()
                .filter(e -> run.getId().equals(e.getSourceDocumentId())
                        && e.getSourceEvent() == com.serp.domain.accounting.PostingEventType.FX_REVALUATION_POSTED)
                .toList();
        assertThat(entries).isNotEmpty();
        for (JournalEntry e : entries) {
            BigDecimal d = e.getLines().stream().map(JournalEntryLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal c = e.getLines().stream().map(JournalEntryLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(d).isEqualByComparingTo(c);
            assertThat(e.getLines()).anyMatch(l -> l.getAccountCode().startsWith("646") || l.getAccountCode().startsWith("656"));
        }
        List<String> allCodes = entries.stream().flatMap(e -> e.getLines().stream())
                .map(JournalEntryLine::getAccountCode).toList();
        assertThat(allCodes).contains("120.01");

        FxRevaluationRun reversed = fxRevaluationService.reverse(COMPANY, run.getId(), 1L);
        assertThat(reversed.getStatus()).isEqualTo("REVERSED");
    }
}
