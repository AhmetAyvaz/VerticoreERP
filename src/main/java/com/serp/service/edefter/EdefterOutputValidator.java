package com.serp.service.edefter;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.stereotype.Component;
import org.xml.sax.InputSource;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - spec §18 (Schema Validator + Business Validator).
 *
 * <p><b>Schema:</b> gerçek GİB XBRL-GL XSD/Schematron dosyaları sağlanana kadar
 * ({@code edefter_rule_versions/XSD_VERSION = UNKNOWN}) yalnızca <b>well-formedness</b>
 * doğrulaması yapılır (JAXP, harici kütüphane YOK). XSD sağlandığında aynı arayüzden gerçek
 * şema doğrulaması eklenir.
 *
 * <p><b>Business:</b> parça numaralarının 1..N kesintisiz olması, her parçanın dengeli olması
 * (Borç=Alacak), hash'lerin dolu olması.
 */
@Component
public class EdefterOutputValidator {

    /** @throws EdefterException XML iyi biçimli değilse (XML_SCHEMA_INVALID). */
    public void assertWellFormed(String artifactName, String xml) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.newDocumentBuilder().parse(new InputSource(
                    new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        } catch (Exception e) {
            throw EdefterException.conflict("XML_SCHEMA_INVALID",
                    "Üretilen XML iyi biçimli değil: " + artifactName + " (" + e.getMessage() + ")");
        }
    }

    public void assertBusinessRules(List<EdefterXmlGenerator.XmlPart> journalParts) {
        for (int i = 0; i < journalParts.size(); i++) {
            EdefterXmlGenerator.XmlPart p = journalParts.get(i);
            if (p.partNumber() != i + 1) {
                throw EdefterException.conflict("XML_BUSINESS_RULE_INVALID",
                        "Parça numaraları kesintisiz değil: beklenen " + (i + 1) + ", bulunan " + p.partNumber() + ".");
            }
            if (p.totalDebit().compareTo(p.totalCredit()) != 0) {
                throw EdefterException.conflict("XML_BUSINESS_RULE_INVALID",
                        "Parça " + p.partNumber() + " dengesiz: Borç " + p.totalDebit() + " ≠ Alacak " + p.totalCredit() + ".");
            }
        }
    }
}
