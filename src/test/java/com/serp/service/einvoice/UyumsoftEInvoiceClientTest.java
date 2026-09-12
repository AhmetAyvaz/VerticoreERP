package com.serp.service.einvoice;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind;
import com.serp.service.integration.IntegrationContext;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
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
    void ublBody_stripsXmlDeclarationAndInvoiceRootTag() {
        String ubl = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\"\n"
                + "         xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\">\n"
                + "  <ext:UBLExtensions><ext:UBLExtension><ext:ExtensionContent></ext:ExtensionContent></ext:UBLExtension></ext:UBLExtensions>\n"
                + "  <cbc:UBLVersionID>2.1</cbc:UBLVersionID>\n"
                + "</Invoice>\n";
        String body = UyumsoftEInvoiceClient.ublBody(ubl);
        assertThat(body).doesNotContain("<?xml");
        assertThat(body).doesNotContain("<Invoice");
        assertThat(body).doesNotContain("</Invoice>");
        assertThat(body).startsWith("<ext:UBLExtensions>");
        assertThat(body).contains("<cbc:UBLVersionID>2.1</cbc:UBLVersionID>");
    }

    @Test
    void overrideSupplierVkn_replacesOnlySignatureAndSupplierParty() {
        String ubl = "<cac:Signature><cbc:ID schemeID=\"VKN_TCKN\">1111111111</cbc:ID>"
                + "<cac:SignatoryParty><cac:PartyIdentification><cbc:ID schemeID=\"VKN\">1111111111</cbc:ID>"
                + "</cac:PartyIdentification></cac:SignatoryParty></cac:Signature>"
                + "<cac:AccountingSupplierParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">1111111111</cbc:ID></cac:PartyIdentification></cac:Party>"
                + "</cac:AccountingSupplierParty>"
                + "<cac:AccountingCustomerParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">2222222222</cbc:ID></cac:PartyIdentification></cac:Party>"
                + "</cac:AccountingCustomerParty>";
        String out = UyumsoftEInvoiceClient.overrideSupplierVkn(ubl, "9000068418");
        // satıcı + imza VKN'si değişti
        assertThat(out).contains("<cbc:ID schemeID=\"VKN_TCKN\">9000068418</cbc:ID>");
        assertThat(out).contains("schemeID=\"VKN\">9000068418</cbc:ID>");
        assertThat(out).doesNotContain("1111111111");
        // alıcı VKN'si KORUNDU
        assertThat(out).contains("<cbc:ID schemeID=\"VKN\">2222222222</cbc:ID>");
    }

    @Test
    void stripXmlDeclaration_keepsFullDespatchAdviceElement() {
        String ubl = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<DespatchAdvice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:DespatchAdvice-2\">"
                + "<cbc:ID>X</cbc:ID></DespatchAdvice>\n";
        String out = UyumsoftEInvoiceClient.stripXmlDeclaration(ubl);
        assertThat(out).doesNotContain("<?xml");
        assertThat(out).startsWith("<DespatchAdvice xmlns=");
        assertThat(out).endsWith("</DespatchAdvice>");
    }

    @Test
    void extractReceiverVkn_readsDeliveryCustomerPartyVkn() {
        String ubl = "<DespatchAdvice>"
                + "<cac:DespatchSupplierParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">1111111111</cbc:ID></cac:PartyIdentification></cac:Party></cac:DespatchSupplierParty>"
                + "<cac:DeliveryCustomerParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">3465005643</cbc:ID></cac:PartyIdentification></cac:Party></cac:DeliveryCustomerParty>"
                + "</DespatchAdvice>";
        assertThat(UyumsoftEInvoiceClient.extractReceiverVkn(ubl)).isEqualTo("3465005643");
        assertThat(UyumsoftEInvoiceClient.extractReceiverVkn("<DespatchAdvice/>")).isNull();
    }

    @Test
    void overrideVknInBlock_replacesOnlyInsideNamedBlock() {
        String ubl = "<cac:DespatchSupplierParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">1111111111</cbc:ID></cac:PartyIdentification></cac:Party></cac:DespatchSupplierParty>"
                + "<cac:DeliveryCustomerParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">2222222222</cbc:ID></cac:PartyIdentification></cac:Party></cac:DeliveryCustomerParty>";
        String out = UyumsoftEInvoiceClient.overrideVknInBlock(ubl,
                "<cac:DespatchSupplierParty>", "</cac:DespatchSupplierParty>", "9000068418");
        assertThat(out).contains("schemeID=\"VKN\">9000068418</cbc:ID>");
        assertThat(out).doesNotContain("1111111111");
        assertThat(out).contains("schemeID=\"VKN\">2222222222</cbc:ID>");
    }

    @Test
    void envelope_declaresUblNamespacesForEmbeddedInvoiceBody() {
        String env = UyumsoftEInvoiceClient.envelope("u", "p", "<tem:SendInvoice/>");
        assertThat(env).contains("xmlns:cbc=\"urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2\"");
        assertThat(env).contains("xmlns:cac=\"urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2\"");
        assertThat(env).contains("xmlns:ext=\"urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2\"");
    }

    @Test
    void profileFromUbl_extractsProfileId() {
        assertThat(UyumsoftEInvoiceClient.profileFromUbl(
                "<Invoice><cbc:ProfileID>EARSIVFATURA</cbc:ProfileID></Invoice>")).isEqualTo("EARSIVFATURA");
        assertThat(UyumsoftEInvoiceClient.profileFromUbl("<Invoice/>")).isNull();
    }

    private static IntegrationContext ctx(Map<String, String> values) {
        return new IntegrationContext(1L, 9L, IntegrationCategory.E_TRANSFORMATION, "UYUMSOFT", true, values);
    }

    @Test
    void routeFor_selectsEndpointAndOperationByDocumentTypeAndProfile() {
        var c = new UyumsoftEInvoiceClient();
        var base = Map.of("baseUrl", "https://ef.uyumsoft.com.tr");

        var eFatura = c.routeFor(ctx(base), DocumentKind.SALES_INVOICE, "TEMELFATURA");
        assertThat(eFatura.url()).isEqualTo("https://ef.uyumsoft.com.tr/Services/Integration");
        assertThat(eFatura.interfaceName()).isEqualTo("IIntegration");
        assertThat(eFatura.operation()).isEqualTo("SendInvoice");

        // e-Arşiv Uyumsoft'ta ayrı servis değil — aynı IIntegration/SendInvoice
        var eArsiv = c.routeFor(ctx(base), DocumentKind.SALES_INVOICE, "EARSIVFATURA");
        assertThat(eArsiv.url()).isEqualTo("https://ef.uyumsoft.com.tr/Services/Integration");
        assertThat(eArsiv.operation()).isEqualTo("SendInvoice");

        var eIrsaliye = c.routeFor(ctx(base), DocumentKind.DESPATCH_ADVICE, "TEMELIRSALIYE");
        assertThat(eIrsaliye.url()).isEqualTo("https://ef.uyumsoft.com.tr/Services/DespatchIntegration");
        assertThat(eIrsaliye.interfaceName()).isEqualTo("IDespatchIntegration");
        assertThat(eIrsaliye.operation()).isEqualTo("SendDespatch");

        // e-SMM → Uyumsoft "Voucher" (varsayılan endpoint)
        var smm = c.routeFor(ctx(base), DocumentKind.E_SMM, "SERBESTMESLEKMAKBUZU");
        assertThat(smm.url()).isEqualTo("https://ef.uyumsoft.com.tr/Services/VoucherIntegration");
        assertThat(smm.interfaceName()).isEqualTo("IVoucherIntegration");
        assertThat(smm.operation()).isEqualTo("SendVoucher");

        // e-Müstahsil → Uyumsoft "ProducerReceipt"
        var mustahsil = c.routeFor(ctx(base), DocumentKind.E_MUSTAHSIL, "MUSTAHSILMAKBUZU");
        assertThat(mustahsil.url()).isEqualTo("https://ef.uyumsoft.com.tr/Services/ProducerReceiptIntegration");
        assertThat(mustahsil.interfaceName()).isEqualTo("IProducerReceiptIntegration");
        assertThat(mustahsil.operation()).isEqualTo("SendProducerReceipt");

        // e-SMM özel servis yolu yapılandırılabilir
        var smmConfigured = c.routeFor(
                ctx(Map.of("baseUrl", "https://ef.uyumsoft.com.tr", "eSmmPath", "/Services/CustomVoucher")),
                DocumentKind.E_SMM, "SERBESTMESLEKMAKBUZU");
        assertThat(smmConfigured.url()).isEqualTo("https://ef.uyumsoft.com.tr/Services/CustomVoucher");
    }

    @Test
    void extractBuyerVkn_andUuid_fromUbl() {
        String ubl = "<Invoice><cbc:UUID>abc-123</cbc:UUID>"
                + "<cac:AccountingCustomerParty><cac:Party><cac:PartyIdentification>"
                + "<cbc:ID schemeID=\"VKN\">1234567890</cbc:ID></cac:PartyIdentification></cac:Party>"
                + "</cac:AccountingCustomerParty></Invoice>";
        assertThat(UyumsoftEInvoiceClient.extractUuid(ubl)).isEqualTo("abc-123");
        assertThat(UyumsoftEInvoiceClient.extractBuyerVkn(ubl)).isEqualTo("1234567890");
    }

    /** bkz. madde 160 devam - e-Arşiv "en az iki karakter" kök nedeni: WSDL CustomerInfo
     * (TargetCustomer) tipinde Title özniteliği de var, alias çözümlenemeyen (e-Arşiv) alıcılar
     * için bu doldurulmalı - önceden hiç okunmuyordu. */
    @Test
    void extractBuyerName_readsPartyNameFromAccountingCustomerParty() {
        String ubl = "<Invoice><cac:AccountingCustomerParty><cac:Party>"
                + "<cac:PartyIdentification><cbc:ID schemeID=\"TCKN\">10000000146</cbc:ID></cac:PartyIdentification>"
                + "<cac:PartyName><cbc:Name>Ahmet Yılmaz</cbc:Name></cac:PartyName>"
                + "</cac:Party></cac:AccountingCustomerParty></Invoice>";
        assertThat(UyumsoftEInvoiceClient.extractBuyerName(ubl)).isEqualTo("Ahmet Yılmaz");
        assertThat(UyumsoftEInvoiceClient.extractBuyerName("<Invoice/>")).isNull();
        // bkz. Party genellikle bilinmiyorsa "-" ile doldurulur (bkz. Party record blankToDash) -
        // bu, GERÇEK bir isim değil, Uyumsoft'a boş/anlamsız bir Title göndermemeliyiz.
        String dashName = "<Invoice><cac:AccountingCustomerParty><cac:Party>"
                + "<cac:PartyName><cbc:Name>-</cbc:Name></cac:PartyName>"
                + "</cac:Party></cac:AccountingCustomerParty></Invoice>";
        assertThat(UyumsoftEInvoiceClient.extractBuyerName(dashName)).isNull();
    }

    @Test
    void extractReceiverName_readsPartyNameFromDeliveryCustomerParty() {
        String ubl = "<DespatchAdvice><cac:DeliveryCustomerParty><cac:Party>"
                + "<cac:PartyName><cbc:Name>Test Alıcı A.Ş.</cbc:Name></cac:PartyName>"
                + "</cac:Party></cac:DeliveryCustomerParty></DespatchAdvice>";
        assertThat(UyumsoftEInvoiceClient.extractReceiverName(ubl)).isEqualTo("Test Alıcı A.Ş.");
        assertThat(UyumsoftEInvoiceClient.extractReceiverName("<DespatchAdvice/>")).isNull();
    }

    @Test
    void resultScope_ignoresSoapSecurityTimestampId() {
        // gerçek yanıt: güvenlik başlığında u:Id="_0", gövdede asıl <Value Id="GUID">
        String body = "<s:Envelope><s:Header><o:Security><u:Timestamp u:Id=\"_0\">"
                + "<u:Created>2026-09-08T11:00:00Z</u:Created></u:Timestamp></o:Security></s:Header>"
                + "<s:Body><SendInvoiceResponse xmlns=\"http://tempuri.org/\">"
                + "<SendInvoiceResult IsSucceded=\"true\" Message=\"OK\">"
                + "<Value Id=\"a1b2c3d4-0000-1111-2222-333344445555\" Number=\"GIB2026000000001\" InvoiceScenario=\"eInvoice\"/>"
                + "</SendInvoiceResult></SendInvoiceResponse></s:Body></s:Envelope>";
        String scope = UyumsoftEInvoiceClient.resultScope(body);
        assertThat(scope).contains("a1b2c3d4-0000-1111-2222-333344445555");
        assertThat(scope).doesNotContain("_0");
        assertThat(scope).doesNotContain("u:Created");
    }

    @Test
    void mapUyumsoftInvoiceStatus_mapsEnumToBusinessStatus() {
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Approved", null)).isEqualTo("ACCEPTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Declined", null)).isEqualTo("REJECTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Error", null)).isEqualTo("REJECTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("SentToGib", null)).isEqualTo("PENDING");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Processing", null)).isEqualTo("PENDING");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus(null, 1300)).isEqualTo("ACCEPTED");
    }

    @Test
    void mapUyumsoftInvoiceStatus_mapsVoucherAndProducerReceiptEnums() {
        // bkz. PROGRESS madde 153 (Faz 2) — VoucherStatus/ProducerReceiptStatus: Signed = kesinleşti
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Signed", null)).isEqualTo("ACCEPTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("EVoucherCanceled", null)).isEqualTo("REJECTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("PReceiptCanceled", null)).isEqualTo("REJECTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Deleted", null)).isEqualTo("REJECTED");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Queued", null)).isEqualTo("PENDING");
    }

    /** bkz. canlı bulgu (PROGRESS madde 163, FAT-2026-000108) - "Queued" durum METNİ dolu ama
     * zarf kodu (1195) {@link GibStatusMapper}'ın 1160-1199 hata aralığına denk geldiğinde,
     * metin kontrol edilmeden koda düşülüyor ve YANLIŞLIKLA REJECTED üretiliyordu. Metin zaten
     * "kesinleşmedi" dediği için koddan BAĞIMSIZ PENDING dönmeli - bu test tam o senaryoyu kilitler
     * (önceki testler `gibCode=null` ile çalıştığından bu regresyonu yakalayamıyordu). */
    @Test
    void mapUyumsoftInvoiceStatus_queuedTextWinsOverErrorRangeEnvelopeCode() {
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Queued", 1195)).isEqualTo("PENDING");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("SentToGib", 1163)).isEqualTo("PENDING");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Processing", 1199)).isEqualTo("PENDING");
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("WaitingForAprovement", 1160)).isEqualTo("PENDING");
        // kontrol: metin gerçekten REJECTED diyorsa (hata aralığında bir kod olsa da) REJECTED kalmalı.
        assertThat(UyumsoftEInvoiceClient.mapUyumsoftInvoiceStatus("Declined", 1195)).isEqualTo("REJECTED");
    }

    @Test
    void between_extractsElementContent() {
        String xml = "<a><gib:eArsivVeriSerbestMeslekMakbuz><x>1</x></gib:eArsivVeriSerbestMeslekMakbuz></a>";
        assertThat(UyumsoftEInvoiceClient.between(xml, "<gib:eArsivVeriSerbestMeslekMakbuz>",
                "</gib:eArsivVeriSerbestMeslekMakbuz>")).isEqualTo("<x>1</x>");
        assertThat(UyumsoftEInvoiceClient.between(xml, "<nope>", "</nope>")).isNull();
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
