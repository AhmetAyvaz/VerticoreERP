package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.company.Company;
import java.io.InputStream;
import java.math.BigDecimal;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Envanter Defteri (E) ve Beratı (EB): imzasız kurallardan, imzalanınca resmî envanter XSD + tüm Schematron'dan geçer. */
class EdefterEnvanterTest {

    @Test
    void inventoryAndBeratPassOfficialRulesWhenSigned() throws Exception {
        Company c = EdefterDefterRaporuTest.company();
        LocalDate asOf = LocalDate.of(2026, 1, 1);
        var ctx = new EdefterXmlGenerator.Ctx(c, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
                Map.of("100", "KASA", "320", "SATICILAR"), id -> null);
        var gen = new EdefterEnvanterGenerator(new EdefterXmlGenerator());
        String e = gen.generateDefter(ctx, asOf, Map.of("100.01", new BigDecimal("150.50"), "100.02", new BigDecimal("10"),
                "320.01", new BigDecimal("-160.50"), "600.01", new BigDecimal("-5"), "102", BigDecimal.ZERO));
        assertThat(e).contains(">assets<").contains(">ENV202601000001<").doesNotContain(">600<");
        String eName = EdefterSchematron.officialName("1234567890", 2026, 1, "E", 0);
        String ebName = EdefterSchematron.officialName("1234567890", 2026, 1, "EB", 0);
        assertThat(new EdefterSchematron().validateUnsigned(EdefterSchematron.Kind.ENVANTER, eName, e)).as("e kuralları").isEmpty();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = getClass().getResourceAsStream("/edefter/test-signer.p12")) {
            ks.load(in, "testpass".toCharArray());
        }
        PrivateKey key = (PrivateKey) ks.getKey("testsigner", "testpass".toCharArray());
        X509Certificate cert = (X509Certificate) ks.getCertificate("testsigner");
        var signed = EdefterXadesSigner.signDefter(e, key, cert);
        assertThat(new EdefterOfficialSchema().validateEnvanter(signed.xml())).as("e xsd").isEmpty();
        assertThat(new EdefterSchematron().validate(EdefterSchematron.Kind.ENVANTER, eName, signed.xml())).as("e tam").isEmpty();

        String eb = EdefterXadesSigner.signBerat(gen.generateBerat(signed.xml(), signed.xml().length()), signed.signatureValue(), key, cert);
        assertThat(new EdefterOfficialSchema().validateEnvanter(eb)).as("eb xsd").isEmpty();
        assertThat(new EdefterSchematron().validate(EdefterSchematron.Kind.ENVANTER_BERAT, ebName, eb)).as("eb tam").isEmpty();
    }
}
