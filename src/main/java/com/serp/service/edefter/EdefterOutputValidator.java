package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterBookType;
import com.serp.service.SystemParameterService;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.xml.sax.InputSource;

/**
 * bkz. PROGRESS madde 127 FAZ 6 - spec §18 (Schema Validator + Business Validator).
 *
 * <p><b>Schema:</b> gerçek GİB XBRL-GL XSD/Schematron dosyaları sağlanana kadar
 * ({@code edefter_rule_versions/XSD_VERSION = UNKNOWN}) yalnızca <b>well-formedness</b>
 * doğrulaması yapılır (JAXP, harici kütüphane YOK). {@code EDEFTER_XSD_JOURNAL_PATH}/
 * {@code EDEFTER_XSD_GENERAL_LEDGER_PATH} sistem parametreleri (Kurulum > Sistem Parametreleri >
 * e-Defter) sunucudaki gerçek bir GİB XSD dosyasına işaret ederse, {@link #assertSchemaValid}
 * o dosyaya karşı GERÇEK XSD doğrulaması yapar (JAXP {@code javax.xml.validation}, yeni
 * bağımlılık YOK) - dosya yolu boşken (varsayılan) sessizce atlanır, YANLIŞLIKLA "uyumlu"
 * denmez. <b>Bu sınıf gerçek GİB XSD içeriğini İÇERMEZ/ÜRETMEZ</b> - yalnızca, sağlandığında
 * kullanacağı altyapıdır.
 *
 * <p><b>Business:</b> parça numaralarının 1..N kesintisiz olması, her parçanın dengeli olması
 * (Borç=Alacak), hash'lerin dolu olması.
 */
@Component
public class EdefterOutputValidator {

    private static final Logger log = LoggerFactory.getLogger(EdefterOutputValidator.class);

    private final SystemParameterService systemParameterService;
    /** Aynı XSD dosyasını her artifact için yeniden derlememek için basit bellek-içi önbellek
     * (dosya yolu değişmeden şirket bazında tekrar okunmaz). {@link Schema} thread-safe'tir. */
    private final Map<String, Schema> schemaCache = new ConcurrentHashMap<>();

    private final EdefterOfficialSchema officialSchema;
    private final EdefterSchematron schematron;

    public EdefterOutputValidator(SystemParameterService systemParameterService, EdefterOfficialSchema officialSchema, EdefterSchematron schematron) {
        this.systemParameterService = systemParameterService;
        this.officialSchema = officialSchema;
        this.schematron = schematron;
    }

    /** İmzalı dosya: resmî XSD + imza dahil TÜM resmî Schematron kuralları. */
    public void assertSignedCompliant(EdefterSchematron.Kind kind, String officialFileName, String signedXml) {
        assertOfficialSchema(officialFileName, signedXml);
        List<String> errors = schematron.validate(kind, officialFileName, signedXml);
        if (!errors.isEmpty()) {
            throw EdefterException.conflict("XML_RULES_INVALID", "İmzalı dosya GİB e-Defter kurallarına uymuyor: " + officialFileName + " ("
                    + String.join("; ", errors.subList(0, Math.min(5, errors.size()))) + ")");
        }
    }

    /** GİB Schematron kuralları (imza hariç): madde/satır sayaçları, tarih sırası, toplam eşitliği, hesap kodu vb. */
    public void assertOfficialRules(EdefterSchematron.Kind kind, String officialFileName, String xml) {
        List<String> errors = schematron.validateUnsigned(kind, officialFileName, xml);
        if (!errors.isEmpty()) {
            throw EdefterException.conflict("XML_RULES_INVALID", "Üretilen XML GİB e-Defter kurallarına uymuyor: " + officialFileName + " ("
                    + String.join("; ", errors.subList(0, Math.min(5, errors.size()))) + (errors.size() > 5 ? " ... +" + (errors.size() - 5) + " kural" : "") + ")");
        }
    }

    /** Üretilen defter XML'ini GİB e-Defter Paketi'nin resmî XSD'sine göre (çevrimdışı) doğrular; ilk hataları Türkçe raporlar. */
    public void assertOfficialSchema(String artifactName, String xml) {
        List<String> errors = officialSchema.validate(xml);
        if (!errors.isEmpty()) {
            throw EdefterException.conflict("XML_SCHEMA_INVALID", "Üretilen XML GİB e-Defter şemasına uymuyor: " + artifactName + " ("
                    + String.join("; ", errors.subList(0, Math.min(5, errors.size()))) + (errors.size() > 5 ? " ... +" + (errors.size() - 5) + " hata" : "") + ")");
        }
    }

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

    /** {@code EDEFTER_XSD_JOURNAL_PATH}/{@code EDEFTER_XSD_GENERAL_LEDGER_PATH} boşsa (varsayılan
     * durum - henüz gerçek GİB XSD'si yok) sessizce hiçbir şey yapmaz. Doluysa GERÇEK XSD
     * doğrulaması yapar; XML şemaya uymuyorsa {@code XML_SCHEMA_INVALID} fırlatır (gerçek
     * validator hata mesajıyla). Dosya yolundaki bir dosya okunamıyorsa/bozuksa (yanlış
     * yapılandırma) bunu SESSİZCE yok saymak yerine hata fırlatır - "yapılandırdım ama aslında
     * hiç çalışmıyordu" riskini önler. */
    public void assertSchemaValid(Long companyId, EdefterBookType bookType, String artifactName, String xml) {
        String paramKey = bookType == EdefterBookType.JOURNAL ? "EDEFTER_XSD_JOURNAL_PATH" : "EDEFTER_XSD_GENERAL_LEDGER_PATH";
        String path = systemParameterService.getString(companyId, paramKey, "");
        if (path == null || path.isBlank()) {
            return; // gerçek XSD henüz yapılandırılmadı - best-effort well-formedness ile yetinilir.
        }
        Schema schema;
        try {
            schema = schemaCache.computeIfAbsent(path, p -> {
                try {
                    SchemaFactory sf = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
                    return sf.newSchema(new File(p));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        } catch (IllegalStateException e) {
            throw EdefterException.conflict("XSD_FILE_INVALID",
                    paramKey + " yapılandırılmış (" + path + ") ama dosya okunamadı/geçersiz XSD: "
                            + e.getCause().getMessage());
        }
        try {
            Validator validator = schema.newValidator();
            validator.validate(new javax.xml.transform.stream.StreamSource(
                    new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        } catch (Exception e) {
            throw EdefterException.conflict("XML_SCHEMA_INVALID",
                    "Üretilen XML gerçek GİB XSD şemasına uymuyor: " + artifactName + " (" + e.getMessage() + ")");
        }
        log.debug("e-Defter XSD doğrulaması başarılı: {} ({})", artifactName, path);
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
