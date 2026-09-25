package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.company.Company;
import com.serp.domain.edefter.EdefterArtifact;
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

/**
 * Üretilen defter (Y) ve berat (YB), test sertifikasıyla imzalanınca GİB'in resmî XSD'sinden VE imza dahil TÜM resmî Schematron
 * kurallarından geçer (imza içermeyen kısmın değil, tam dosyanın uyumluluğunun kanıtı).
 */
class EdefterXadesSignerTest {

    @Test
    void signedJournalAndBeratPassOfficialXsdAndFullSchematron() throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = getClass().getResourceAsStream("/edefter/test-signer.p12")) {
            ks.load(in, "testpass".toCharArray());
        }
        PrivateKey key = (PrivateKey) ks.getKey("testsigner", "testpass".toCharArray());
        X509Certificate cert = (X509Certificate) ks.getCertificate("testsigner");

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
        EdefterPeriod p = new EdefterPeriod();
        p.setPeriodYear(2026);
        p.setPeriodMonth(3);
        p.setStartDate(LocalDate.of(2026, 3, 1));
        p.setEndDate(LocalDate.of(2026, 3, 31));
        JournalEntry e = new JournalEntry();
        e.setEntryNumber("F-1");
        e.setEntryDate(LocalDate.of(2026, 3, 2));
        e.setEdefterJournalNumber(1L);
        JournalEntryLine d = new JournalEntryLine();
        d.setAccountCode("100.01");
        d.setDebit(new BigDecimal("120"));
        d.setEdefterLineNumber(1L);
        JournalEntryLine cr = new JournalEntryLine();
        cr.setAccountCode("600.01");
        cr.setCredit(new BigDecimal("100"));
        cr.setEdefterLineNumber(2L);
        JournalEntryLine kdv = new JournalEntryLine();
        kdv.setAccountCode("391.01");
        kdv.setCredit(new BigDecimal("20"));
        kdv.setEdefterLineNumber(3L);
        e.addLine(d);
        e.addLine(cr);
        e.addLine(kdv);
        var ctx = new EdefterXmlGenerator.Ctx(c, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), Map.of(), id -> "Ali Can");
        String defter = new EdefterXmlGenerator().generateJournal(ctx, p, List.of(e), 0, 0).get(0).xml();

        EdefterXadesSigner.Signed signedDefter = EdefterXadesSigner.signDefter(defter, key, cert);
        EdefterArtifact art = new EdefterArtifact();
        art.setSha256Hash("h");
        art.setFileSize((long) signedDefter.xml().length());
        String nosign = new EdefterBeratGenerator().generateBerat(defter, art, List.of(e), true);
        String signedBerat = EdefterXadesSigner.signBerat(nosign, signedDefter.signatureValue(), key, cert);

        EdefterOfficialSchema xsd = new EdefterOfficialSchema();
        EdefterSchematron sch = new EdefterSchematron();
        assertThat(xsd.validate(signedDefter.xml())).as("imzalı defter xsd").isEmpty();
        assertThat(sch.validate(EdefterSchematron.Kind.YEVMIYE, EdefterSchematron.officialName("1234567890", 2026, 3, "Y", 0), signedDefter.xml()))
                .as("imzalı defter schematron").isEmpty();
        assertThat(xsd.validate(signedBerat)).as("imzalı berat xsd").isEmpty();
        assertThat(sch.validate(EdefterSchematron.Kind.BERAT, EdefterSchematron.officialName("1234567890", 2026, 3, "YB", 0), signedBerat))
                .as("imzalı berat schematron").isEmpty();
    }
}
