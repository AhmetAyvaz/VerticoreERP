package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.accounting.JournalDocumentType;
import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterPeriod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Üretilen Yevmiye (Y) ve Kebir (K) XML'i GİB'in resmî XSD'sinden geçer; eksik mükellef bilgisi üretimi durdurur. */
class EdefterXbrlGeneratorTest {

    private final EdefterXmlGenerator generator = new EdefterXmlGenerator();
    private final EdefterOfficialSchema schema = new EdefterOfficialSchema();
    private final EdefterSchematron schematron = new EdefterSchematron();

    private static Company company() {
        Company c = new Company();
        c.setName("Demo Ticaret A.Ş.");
        c.setTaxNumber("1234567890");
        c.setPhone("03121111111");
        c.setEmail("info@demo.com.tr");
        c.setWebsite("www.demo.com.tr");
        c.setAddress("Atatürk Caddesi");
        c.setBuildingNumber("26/4");
        c.setCity("Ankara");
        c.setPostalCode("06110");
        c.setCountry("Türkiye");
        c.setNaceCode("47.19.01");
        c.setAccountantName("SMMM Ali Can");
        c.setAccountantEngagement("SMMM sözleşmesi, 2017-01-01, M10120");
        c.setAccountantStreet("Cumhuriyet Caddesi");
        c.setAccountantCity("Ankara");
        return c;
    }

    private static EdefterPeriod period() {
        EdefterPeriod p = new EdefterPeriod();
        p.setPeriodYear(2026);
        p.setPeriodMonth(3);
        p.setStartDate(LocalDate.of(2026, 3, 1));
        p.setEndDate(LocalDate.of(2026, 3, 31));
        return p;
    }

    private static JournalEntry entry(long no, long firstLine, String date, String debitAcc, String creditAcc, String amount, boolean invoice) {
        JournalEntry e = new JournalEntry();
        e.setEntryNumber("F-" + no);
        e.setEntryDate(LocalDate.parse(date));
        e.setEdefterJournalNumber(no);
        e.setDescription("Test fişi " + no);
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode(debitAcc);
        d.setDebit(new BigDecimal(amount));
        d.setEdefterLineNumber(firstLine);
        JournalEntryLine c = new JournalEntryLine();
        c.setAccountCode(creditAcc);
        c.setCredit(new BigDecimal(amount));
        c.setEdefterLineNumber(firstLine + 1);
        if (invoice) {
            d.setDocumentType(JournalDocumentType.FATURA);
            d.setDocumentNumber("FTR2026000001");
            d.setDocumentDate(LocalDate.parse(date));
        }
        e.addLine(d);
        e.addLine(c);
        return e;
    }

    private EdefterXmlGenerator.Ctx ctx(Company c) {
        return new EdefterXmlGenerator.Ctx(c, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
                Map.of("100", "KASA", "100.01", "TL Kasası", "600", "YURTİÇİ SATIŞLAR", "600.01", "Yurtiçi Satışlar", "320", "SATICILAR"),
                id -> "Ali Can");
    }

    @Test
    void journalAndLedgerPassOfficialSchema() {
        List<JournalEntry> entries = List.of(
                entry(1, 1, "2026-03-02", "100.01", "600.01", "1250.50", true),
                entry(2, 3, "2026-03-05", "100.01", "320", "80", false));
        EdefterXmlGenerator.Ctx ctx = ctx(company());

        var journal = generator.generateJournal(ctx, period(), entries, 0, 0);
        var ledger = generator.generateGeneralLedger(ctx, period(), entries);

        assertThat(journal).hasSize(1);
        assertThat(schema.validate(journal.get(0).xml())).as("yevmiye").isEmpty();
        assertThat(schema.validate(ledger.xml())).as("kebir").isEmpty();
        // GİB Schematron kuralları (madde sayacı, satır numarası, tarih, toplam, hesap kodu vb.)
        assertThat(schematron.validateUnsigned(EdefterSchematron.Kind.YEVMIYE, EdefterSchematron.officialName("1234567890", 2026, 3, "Y", 0), journal.get(0).xml()))
                .as("yevmiye schematron").isEmpty();
        assertThat(schematron.validateUnsigned(EdefterSchematron.Kind.KEBIR, EdefterSchematron.officialName("1234567890", 2026, 3, "K", 0), ledger.xml()))
                .as("kebir schematron").isEmpty();
        assertThat(journal.get(0).totalDebit()).isEqualByComparingTo("1330.50");
        assertThat(journal.get(0).xml()).contains(">YEV202603000001<").contains(">invoice<").contains(">1250.50<");
        assertThat(ledger.xml()).contains(">KEB202603000001<");
    }

    @Test
    void incompleteEntityProfileStopsGenerationWithReadableList() {
        Company c = company();
        c.setNaceCode(null);
        c.setAccountantName(" ");
        assertThatThrownBy(() -> generator.generateJournal(ctx(c), period(), List.of(), 0, 0))
                .isInstanceOf(EdefterException.class)
                .hasMessageContaining("Faaliyet kodu").hasMessageContaining("Mali müşavir adı");
    }
}
