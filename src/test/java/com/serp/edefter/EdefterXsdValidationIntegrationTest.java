package com.serp.edefter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.edefter.EdefterEnums.EdefterBookType;
import com.serp.domain.parameter.ParameterDataType;
import com.serp.domain.parameter.SystemParameter;
import com.serp.repository.SystemParameterRepository;
import com.serp.service.edefter.EdefterException;
import com.serp.service.edefter.EdefterOutputValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "mali müşavir gözüyle e-Defter incelemesi" madde 7 (gerçek GİB XSD/Schematron
 * doğrulaması) - bu bir GERÇEK GİB XSD'si DEĞİLDİR (Claude/geliştirici bunu icat edemez, bkz.
 * {@link EdefterOutputValidator} sınıf yorumu); yalnızca {@code EDEFTER_XSD_JOURNAL_PATH}/
 * {@code EDEFTER_XSD_GENERAL_LEDGER_PATH} sistem parametresi bir dosyaya işaret ettiğinde
 * altyapının GERÇEKTEN çalıştığını (dosyayı okuyup, gerçek XML şema doğrulaması yapıp, uymayan
 * XML'i reddettiğini) minimal, kontrollü bir test XSD'siyle kanıtlar - gerçek GİB dosyası
 * sağlandığında AYNI yolun kullanılacağının güvencesidir.
 */
@SpringBootTest
@Transactional
class EdefterXsdValidationIntegrationTest {

    private static final Long COMPANY = 1L;
    private static final String MINIMAL_XSD = """
            <?xml version="1.0" encoding="UTF-8"?>
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
              <xs:element name="Test">
                <xs:complexType>
                  <xs:sequence>
                    <xs:element name="Value" type="xs:string"/>
                  </xs:sequence>
                </xs:complexType>
              </xs:element>
            </xs:schema>
            """;

    @Autowired EdefterOutputValidator outputValidator;
    @Autowired SystemParameterRepository systemParameterRepository;

    private void setParam(String key, String value) {
        SystemParameter sp = systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, key).orElseGet(() -> {
            SystemParameter n = new SystemParameter();
            n.setCompanyId(COMPANY);
            n.setParamKey(key);
            n.setModule("EDEFTER");
            n.setDataType(ParameterDataType.STRING);
            return n;
        });
        sp.setParamValue(value);
        systemParameterRepository.saveAndFlush(sp);
    }

    @Test
    void assertSchemaValid_noPathConfigured_skipsSilently_evenForGarbageXml() {
        // EDEFTER_XSD_JOURNAL_PATH hic ayarlanmamis (varsayilan durum, bugunku production hali) -
        // gercekte hicbir semaya uymayacak bir XML bile reddedilmemeli (best-effort ile yetinilir).
        outputValidator.assertSchemaValid(COMPANY, EdefterBookType.JOURNAL, "test.xml", "<TamamenAlakasizXml/>");
        // exception firlamadiysa test gecti.
    }

    @Test
    void assertSchemaValid_pathConfigured_conformingXml_passes() throws IOException {
        Path xsd = Files.createTempFile("edefter-test", ".xsd");
        Files.writeString(xsd, MINIMAL_XSD);
        setParam("EDEFTER_XSD_JOURNAL_PATH", xsd.toAbsolutePath().toString());

        outputValidator.assertSchemaValid(COMPANY, EdefterBookType.JOURNAL, "ok.xml",
                "<Test><Value>ok</Value></Test>");
        // exception firlamadiysa test gecti - gercek XSD dogrulamasi CALISTI ve XML'i kabul etti.
    }

    @Test
    void assertSchemaValid_pathConfigured_nonConformingXml_rejectedWithRealValidatorMessage() throws IOException {
        Path xsd = Files.createTempFile("edefter-test", ".xsd");
        Files.writeString(xsd, MINIMAL_XSD);
        setParam("EDEFTER_XSD_JOURNAL_PATH", xsd.toAbsolutePath().toString());

        assertThatThrownBy(() -> outputValidator.assertSchemaValid(COMPANY, EdefterBookType.JOURNAL, "bad.xml",
                "<Test><YanlisElement>ok</YanlisElement></Test>"))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> {
                    assertThat(((EdefterException) e).getCode()).isEqualTo("XML_SCHEMA_INVALID");
                    assertThat(e.getMessage()).contains("bad.xml");
                });
    }

    @Test
    void assertSchemaValid_pathConfiguredButFileMissing_rejectedAsMisconfiguration() {
        setParam("EDEFTER_XSD_GENERAL_LEDGER_PATH", "/hic/boyle/bir/dosya/yok.xsd");

        assertThatThrownBy(() -> outputValidator.assertSchemaValid(COMPANY, EdefterBookType.GENERAL_LEDGER, "kebir.xml",
                "<Test><Value>ok</Value></Test>"))
                .isInstanceOf(EdefterException.class)
                .satisfies(e -> assertThat(((EdefterException) e).getCode()).isEqualTo("XSD_FILE_INVALID"));
    }

    @Test
    void assertSchemaValid_journalPathDoesNotAffectGeneralLedgerValidation() throws IOException {
        // Yevmiye icin XSD ayarlandi ama Kebir icin AYARLANMADI - Kebir dogrulamasi hala best-effort
        // (skip) olmali, Yevmiye XSD'sine karsi yanlislikla degerlendirilmemeli.
        Path xsd = Files.createTempFile("edefter-test-jr", ".xsd");
        Files.writeString(xsd, MINIMAL_XSD);
        setParam("EDEFTER_XSD_JOURNAL_PATH", xsd.toAbsolutePath().toString());

        outputValidator.assertSchemaValid(COMPANY, EdefterBookType.GENERAL_LEDGER, "kebir.xml",
                "<AlakasizKebirYapisi/>");
        // exception firlamadiysa (skip edildiyse) test gecti.
    }
}
