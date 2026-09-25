package com.serp.service.edefter;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.company.Company;
import java.io.InputStream;
import java.math.BigDecimal;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.util.List;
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
                "320.01", new BigDecimal("-160.50"), "600.01", new BigDecimal("-5"), "102", BigDecimal.ZERO, "153.01", new BigDecimal("100")),
                List.of(new EdefterEnvanterGenerator.StockLine("153.01", "STK-1", "Ekran & Kablo", new BigDecimal("3"), "C62", new BigDecimal("60.00"))));
        assertThat(e).contains("<gl-bus:measurableID contextRef=\"assets_context\">STK-1<").contains(">C62<").contains(">40.00<");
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

    @Test
    void stockExceedingLedgerBalanceStopsExport() {
        var ctx = new EdefterXmlGenerator.Ctx(EdefterDefterRaporuTest.company(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), Map.of(), id -> null);
        var gen = new EdefterEnvanterGenerator(new EdefterXmlGenerator());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> gen.generateDefter(ctx, LocalDate.of(2026, 1, 1),
                Map.of("153.01", new BigDecimal("10")),
                List.of(new EdefterEnvanterGenerator.StockLine("153.01", "S", "Ürün", BigDecimal.ONE, "C62", new BigDecimal("20")))))
                .hasMessageContaining("uzlaştırılmalı");
    }
}
