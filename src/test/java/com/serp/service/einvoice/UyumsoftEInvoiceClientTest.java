package com.serp.service.einvoice;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/** bkz. "Integration Hub" - Uyumsoft SOAP zarf/sıkıştırma/durum-eşleme birim testleri (ağ YOK). */
class UyumsoftEInvoiceClientTest {

    @Test
    void envelope_hasWsSecurityUsernameToken() {
        String env = UyumsoftEInvoiceClient.envelope("u1", "p1&<>", "<tem:Ping/>");
        assertThat(env).contains("<wsse:Username>u1</wsse:Username>");
        assertThat(env).contains("PasswordText");
        // şifredeki özel karakterler XML-escape edilmeli
        assertThat(env).contains("p1&amp;&lt;&gt;");
        assertThat(env).contains("<tem:Ping/>");
        assertThat(env).contains("http://schemas.xmlsoap.org/soap/envelope/");
    }

    @Test
    void gzipBase64_roundTrips() throws Exception {
        String xml = "<Invoice><cbc:ID>INV-1</cbc:ID></Invoice>";
        String b64 = UyumsoftEInvoiceClient.gzipBase64(xml);
        byte[] gz = Base64.getDecoder().decode(b64);
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo(xml);
        }
    }

    @Test
    void mapStatus_normalizesGibVocabulary() {
        assertThat(UyumsoftEInvoiceClient.mapStatus("Approved")).isEqualTo("ACCEPTED");
        assertThat(UyumsoftEInvoiceClient.mapStatus("REDDEDILDI")).isEqualTo("REJECTED");
        assertThat(UyumsoftEInvoiceClient.mapStatus("Kismen")).isEqualTo("PARTIAL");
        assertThat(UyumsoftEInvoiceClient.mapStatus("waiting")).isEqualTo("PENDING");
    }
}
