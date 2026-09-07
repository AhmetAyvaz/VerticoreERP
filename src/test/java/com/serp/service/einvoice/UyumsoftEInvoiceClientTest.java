package com.serp.service.einvoice;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;

/** bkz. "Tüm e-Dönüşüm Modülleri" - Uyumsoft SOAP zarf / ZIP paketleme / profil sniff birim testleri (ağ YOK). */
class UyumsoftEInvoiceClientTest {

    @Test
    void envelope_hasWsSecurityUsernameToken_andEscapesSpecialChars() {
        String env = UyumsoftEInvoiceClient.envelope("u1", "p1&<>", "<tem:Ping/>");
        assertThat(env).contains("<wsse:Username>u1</wsse:Username>");
        assertThat(env).contains("PasswordText");
        assertThat(env).contains("p1&amp;&lt;&gt;");
        assertThat(env).contains("<tem:Ping/>");
        assertThat(env).contains("http://schemas.xmlsoap.org/soap/envelope/");
    }

    @Test
    void zipBase64_producesPkzip_notGzip() throws Exception {
        String xml = "<Invoice><cbc:ID>FAT-1</cbc:ID></Invoice>";
        String b64 = UyumsoftEInvoiceClient.zipBase64("FAT-1.xml", xml);
        byte[] zipBytes = Base64.getDecoder().decode(b64);
        // PKZip imzası: 'P','K',0x03,0x04
        assertThat(zipBytes[0]).isEqualTo((byte) 0x50);
        assertThat(zipBytes[1]).isEqualTo((byte) 0x4B);
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            var entry = in.getNextEntry();
            assertThat(entry.getName()).isEqualTo("FAT-1.xml");
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo(xml);
        }
    }

    @Test
    void profileFromUbl_extractsProfileId() {
        assertThat(UyumsoftEInvoiceClient.profileFromUbl(
                "<Invoice><cbc:ProfileID>EARSIVFATURA</cbc:ProfileID></Invoice>")).isEqualTo("EARSIVFATURA");
        assertThat(UyumsoftEInvoiceClient.profileFromUbl("<Invoice/>")).isNull();
    }

    @Test
    void gibStatusMapper_normalizesCodes() {
        assertThat(GibStatusMapper.fromEnvelopeCode(1300)).isEqualTo("ACCEPTED");
        assertThat(GibStatusMapper.fromEnvelopeCode(1200)).isEqualTo("PENDING");
        assertThat(GibStatusMapper.fromEnvelopeCode(1163)).isEqualTo("REJECTED");
        assertThat(GibStatusMapper.fromEnvelopeCode(null)).isEqualTo("PENDING");
        assertThat(GibStatusMapper.combined(1300, "RED")).isEqualTo("REJECTED"); // fatura durumu önceliklidir
        assertThat(GibStatusMapper.combined(1163, "KABUL")).isEqualTo("ACCEPTED");
        assertThat(GibStatusMapper.combined(null, "KISMEN KABUL")).isEqualTo("PARTIAL");
    }
}
