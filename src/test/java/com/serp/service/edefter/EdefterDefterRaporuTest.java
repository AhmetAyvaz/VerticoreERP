package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterPeriod;
import java.io.InputStream;
import java.math.BigDecimal;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Defter Raporu (mizan): ana hesap başına D ve C satırı; imzasız kurallardan, imzalanınca resmî XSD + tüm Schematron'dan geçer. */
class EdefterDefterRaporuTest {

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
        return c;
    }

    static JournalEntry entry(String d, String c, String amount) {
        JournalEntry e = new JournalEntry();
        e.setEntryNumber("F");
        e.setEntryDate(LocalDate.of(2026, 3, 2));
        JournalEntryLine a = new JournalEntryLine();
        a.setAccountCode(d);
        a.setDebit(new BigDecimal(amount));
        JournalEntryLine b = new JournalEntryLine();
        b.setAccountCode(c);
        b.setCredit(new BigDecimal(amount));
        e.addLine(a);
        e.addLine(b);
        return e;
    }

    @Test
    void trialBalanceReportPassesRulesAndSignedPassesEverything() throws Exception {
        EdefterPeriod p = new EdefterPeriod();
        p.setPeriodYear(2026);
        p.setPeriodMonth(3);
        p.setStartDate(LocalDate.of(2026, 3, 1));
        p.setEndDate(LocalDate.of(2026, 3, 31));
        var ctx = new EdefterXmlGenerator.Ctx(company(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
                Map.of("100", "KASA", "600", "YURTİÇİ SATIŞLAR"), id -> "Ali Can");
        String xml = new EdefterDefterRaporuGenerator(new EdefterXmlGenerator())
                .generate(ctx, p, List.of(entry("100.01", "600.01", "100"), entry("100.01", "320.01", "50.50")));

        javax.xml.parsers.DocumentBuilderFactory f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(xml).contains(">trialbalance<").contains(">EDR202603000001<").contains(">150.50<");
        String name = EdefterSchematron.officialName("1234567890", 2026, 3, "DR", 0);
        assertThat(new EdefterSchematron().validateUnsigned(EdefterSchematron.Kind.RAPOR, name, xml)).as("dr kuralları").isEmpty();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = getClass().getResourceAsStream("/edefter/test-signer.p12")) {
            ks.load(in, "testpass".toCharArray());
        }
        String signed = EdefterXadesSigner.signRapor(xml, (PrivateKey) ks.getKey("testsigner", "testpass".toCharArray()),
                (X509Certificate) ks.getCertificate("testsigner"));
        assertThat(new EdefterOfficialSchema().validate(signed)).as("dr xsd").isEmpty();
        assertThat(new EdefterSchematron().validate(EdefterSchematron.Kind.RAPOR, name, signed)).as("dr tam schematron").isEmpty();
    }
}
