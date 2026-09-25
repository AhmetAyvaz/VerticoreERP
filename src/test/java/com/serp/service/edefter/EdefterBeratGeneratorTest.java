package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.accounting.JournalEntry;
import com.serp.domain.accounting.JournalEntryLine;
import com.serp.domain.edefter.EdefterArtifact;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Üretilen berat (nosign), imza eklenince resmî XSD'den geçer; imza dışındaki resmî Schematron kuralları (vergi detayı 10 satır vb.) sağlanır. */
class EdefterBeratGeneratorTest {

    private static final String SIGNATURE = """
            <ds:SignatureValue Id="sv1">AAAA</ds:SignatureValue>
            <ds:Signature Id="sig1"><ds:SignedInfo><ds:CanonicalizationMethod Algorithm="http://www.w3.org/TR/2001/REC-xml-c14n-20010315"/>
            <ds:SignatureMethod Algorithm="http://www.w3.org/2001/04/xmldsig-more#rsa-sha256"/>
            <ds:Reference URI=""><ds:DigestMethod Algorithm="http://www.w3.org/2001/04/xmlenc#sha256"/><ds:DigestValue>AAAA</ds:DigestValue></ds:Reference>
            </ds:SignedInfo><ds:SignatureValue>AAAA</ds:SignatureValue></ds:Signature>
            """;

    private final EdefterBeratGenerator berat = new EdefterBeratGenerator();
    private final EdefterOfficialSchema schema = new EdefterOfficialSchema();
    private final EdefterSchematron schematron = new EdefterSchematron();

    @Test
    void journalBeratHasTaxDetailAndValidatesOnceSigned() throws Exception {
        // Y dosyası: GİB örnek yevmiye dosyası (imzalı); berat bunun mükellef/dönem bilgisini kullanır
        String defter = java.nio.file.Files.readString(java.nio.file.Paths.get("src/test/resources/edefter/gib-samples/1234567808-201804-Y-000000.xml"));
        EdefterArtifact art = new EdefterArtifact();
        art.setSha256Hash("abc123");
        art.setFileSize(63_000L);
        JournalEntry e = new JournalEntry();
        JournalEntryLine kdv = new JournalEntryLine();
        kdv.setAccountCode("391.01");
        kdv.setCredit(new BigDecimal("216"));
        JournalEntryLine sales = new JournalEntryLine();
        sales.setAccountCode("600.01");
        sales.setCredit(new BigDecimal("1200"));
        e.addLine(kdv);
        e.addLine(sales);
        e.setEntryDate(LocalDate.of(2018, 4, 5));

        String nosign = berat.generateBerat(defter, art, List.of(e), true);

        assertThat(nosign).contains("<gl-bus:numberOfEntries").contains(">1<").contains("period_change").contains(">216.00<").contains(">1200.00<");
        assertThat(nosign).contains("defteri beratı.").contains(">0.06<"); // 63.000 B ≈ 0,06 MB
        String signed = nosign.replace("</edefter:berat>", SIGNATURE + "</edefter:berat>");
        assertThat(schema.validate(signed)).as("berat xsd").isEmpty();
        assertThat(schematron.validateUnsigned(EdefterSchematron.Kind.BERAT, "1234567808-201804-YB-000000.xml", nosign)).as("berat kuralları").isEmpty();
    }
}
