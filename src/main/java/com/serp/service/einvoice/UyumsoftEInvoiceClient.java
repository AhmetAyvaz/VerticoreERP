package com.serp.service.einvoice;

import com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorQueryResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorSendResult;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationResult;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" - Uyumsoft e-Fatura/e-İrsaliye <b>BasicIntegration</b> SOAP entegratörü.
 * Generic ham-XML-POST'un aksine Uyumsoft SOAP 1.1 + WS-Security {@code UsernameToken} kullanır;
 * UBL-TR belge GZIP + Base64 ile {@code AttachmentTypeInfo}'ya sarılır. JDK {@link HttpClient}
 * kullanılır (yeni bağımlılık YOK).
 *
 * <p>Uç noktalar (yapılandırılabilir - {@code serviceUrl}):
 * <ul>
 *   <li>Test: {@code https://efaturatest.uyumsoft.com.tr/Services/BasicIntegration}</li>
 *   <li>Canlı: {@code https://efatura.uyumsoft.com.tr/Services/BasicIntegration}</li>
 * </ul>
 * Operasyon adları/alanları Uyumsoft BasicIntegration arayüzüne göredir ({@code http://tempuri.org/});
 * kurulum dokümanınızdaki WSDL ile küçük farklar olursa yalnızca zarf metni güncellenir - kimlik
 * doğrulama, GZIP+Base64 ve fault ayrıştırma mekaniği aynıdır.
 */
@Component
public class UyumsoftEInvoiceClient {

    public static final String PROVIDER_CODE = "UYUMSOFT";
    public static final String DEFAULT_TEST_URL = "https://efaturatest.uyumsoft.com.tr/Services/BasicIntegration";

    private static final Logger log = LoggerFactory.getLogger(UyumsoftEInvoiceClient.class);
    private static final String NS = "http://tempuri.org/";
    private static final Pattern FAULT = Pattern.compile("(?s)<(?:\\w+:)?Fault>.*?<(?:\\w+:)?(?:faultstring|Text|Reason)[^>]*>(.*?)</");
    private static final Pattern SEND_RESULT = Pattern.compile("(?s)<(?:\\w+:)?(?:IsSucceded|IsSuccess|Succeeded)>\\s*(true|false)\\s*</");
    private static final Pattern STATUS_VALUE = Pattern.compile("(?s)<(?:\\w+:)?(?:State|Status|InvoiceStatus)>\\s*([A-Za-z_]+)\\s*</");
    private static final Pattern MESSAGE = Pattern.compile("(?s)<(?:\\w+:)?(?:Message|Description|ExplanationText)>(.*?)</");

    // ── EInvoiceIntegratorClient'ın çağırdığı yüzey ──

    public IntegratorSendResult send(IntegrationContext ctx, DocumentKind kind, String ublXml) {
        String url = ctx.get("serviceUrl", DEFAULT_TEST_URL);
        String localId = extractLocalId(ublXml, kind);
        String gzB64;
        try {
            gzB64 = gzipBase64(ublXml);
        } catch (Exception e) {
            return new IntegratorSendResult(false, null, null, "Belge sıkıştırılamadı: " + e.getMessage());
        }
        String body = """
                <tem:SendInvoice>
                  <tem:invoiceData>
                    <tem:FileName>%s.xml</tem:FileName>
                    <tem:BinaryData>%s</tem:BinaryData>
                    <tem:DataFormat>UBL_TR</tem:DataFormat>
                    <tem:IsCompressed>true</tem:IsCompressed>
                  </tem:invoiceData>
                  <tem:localReferenceId>%s</tem:localReferenceId>
                </tem:SendInvoice>
                """.formatted(xmlEscape(localId), gzB64, xmlEscape(localId));

        HttpResponse<String> resp = call(ctx, url, "SendInvoice", body);
        if (resp == null) {
            return new IntegratorSendResult(false, null, null, "Uyumsoft servisine erişilemedi.");
        }
        String fault = faultOf(resp.body());
        if (fault != null || resp.statusCode() >= 400) {
            return new IntegratorSendResult(false, resp.statusCode(), trim(resp.body()),
                    "Uyumsoft: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        Matcher m = SEND_RESULT.matcher(resp.body());
        boolean ok = !m.find() || "true".equalsIgnoreCase(m.group(1));
        String msg = firstGroup(MESSAGE, resp.body());
        return new IntegratorSendResult(ok, resp.statusCode(), trim(resp.body()),
                ok ? null : "Uyumsoft belgeyi kabul etmedi: " + (msg != null ? msg : "bilinmeyen"));
    }

    public IntegratorQueryResult query(IntegrationContext ctx, String uuidOrLocalId) {
        String url = ctx.get("serviceUrl", DEFAULT_TEST_URL);
        String body = """
                <tem:GetInvoiceStatus>
                  <tem:parameters>
                    <tem:LocalReferenceId>%s</tem:LocalReferenceId>
                    <tem:Uuid>%s</tem:Uuid>
                  </tem:parameters>
                </tem:GetInvoiceStatus>
                """.formatted(xmlEscape(uuidOrLocalId), xmlEscape(uuidOrLocalId));

        HttpResponse<String> resp = call(ctx, url, "GetInvoiceStatus", body);
        if (resp == null) {
            return new IntegratorQueryResult(false, null, "Uyumsoft servisine erişilemedi.");
        }
        String fault = faultOf(resp.body());
        if (fault != null || resp.statusCode() >= 400) {
            return new IntegratorQueryResult(false, null,
                    "Uyumsoft: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        String raw = firstGroup(STATUS_VALUE, resp.body());
        if (raw == null) {
            return new IntegratorQueryResult(false, null, "Uyumsoft yanıtında durum alanı bulunamadı.");
        }
        return new IntegratorQueryResult(true, mapStatus(raw), null);
    }

    /** bkz. IntegrationProviderHandler.healthCheck - hafif bir okuma çağrısıyla kimlik + erişim testi. */
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        String url = ctx.get("serviceUrl", DEFAULT_TEST_URL);
        if (ctx.get("username", "").isBlank() || ctx.get("password", "").isBlank()) {
            return IntegrationResult.notConfigured("Uyumsoft kullanıcı adı / şifre girilmedi.");
        }
        // GetInboxInvoiceList - bugünden bugüne: boş liste döner ama kimlik + bağlantı doğrulanır.
        String today = java.time.LocalDate.now().toString();
        String body = """
                <tem:GetInboxInvoiceList>
                  <tem:parameters>
                    <tem:StartDate>%sT00:00:00</tem:StartDate>
                    <tem:EndDate>%sT23:59:59</tem:EndDate>
                  </tem:parameters>
                </tem:GetInboxInvoiceList>
                """.formatted(today, today);

        HttpResponse<String> resp = call(ctx, url, "GetInboxInvoiceList", body);
        if (resp == null) {
            return IntegrationResult.unreachable("Uyumsoft servisine (" + url + ") erişilemedi.");
        }
        String fault = faultOf(resp.body());
        if (resp.statusCode() == 401 || resp.statusCode() == 403
                || (fault != null && fault.toLowerCase(java.util.Locale.ROOT).matches(".*(yetki|auth|credential|kullan|şifre|password).*"))) {
            return new IntegrationResult("AUTH_ERROR", resp.statusCode(), trim(resp.body()),
                    "Uyumsoft kimlik doğrulaması reddedildi: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        if (fault != null) {
            // servis yanıt verdi ama operasyon şeması farklı olabilir - bağlantı+TLS sağlıklı sayılır
            log.info("Uyumsoft health-check SOAP fault (bağlantı sağlıklı): {}", fault);
            return new IntegrationResult("HEALTHY", resp.statusCode(), trim(resp.body()),
                    "Servise erişildi; operasyon yanıtı: " + fault);
        }
        if (resp.statusCode() < 500) {
            return new IntegrationResult("HEALTHY", resp.statusCode(), trim(resp.body()), null);
        }
        return new IntegrationResult("UNREACHABLE", resp.statusCode(), trim(resp.body()),
                "Uyumsoft HTTP " + resp.statusCode() + " döndü.");
    }

    // ── SOAP çekirdeği ──

    private HttpResponse<String> call(IntegrationContext ctx, String url, String operation, String bodyXml) {
        int timeoutMs = ctx.getInt("timeoutMs", 30000);
        String envelope = envelope(ctx.get("username", ""), ctx.get("password", ""), bodyXml);
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "text/xml; charset=UTF-8")
                    .header("SOAPAction", "\"" + NS + "IBasicIntegration/" + operation + "\"")
                    .POST(HttpRequest.BodyPublishers.ofString(envelope, StandardCharsets.UTF_8))
                    .build();
            return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("Uyumsoft SOAP çağrısı başarısız ({} {}): {}", operation, url, e.toString());
            return null;
        }
    }

    /** SOAP 1.1 + WS-Security UsernameToken (PasswordText). */
    static String envelope(String username, String password, String bodyXml) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:tem="http://tempuri.org/">
                  <s:Header>
                    <wsse:Security s:mustUnderstand="1"
                        xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">
                      <wsse:UsernameToken>
                        <wsse:Username>%s</wsse:Username>
                        <wsse:Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText">%s</wsse:Password>
                      </wsse:UsernameToken>
                    </wsse:Security>
                  </s:Header>
                  <s:Body>
                %s
                  </s:Body>
                </s:Envelope>
                """.formatted(xmlEscape(username), xmlEscape(password), bodyXml);
    }

    static String gzipBase64(String xml) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
            gz.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        return Base64.getEncoder().encodeToString(bos.toByteArray());
    }

    /** GİB durum sözlüğü → SERP'in beklediği ACCEPTED/REJECTED/PARTIAL/PENDING. */
    static String mapStatus(String raw) {
        String s = raw.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (s) {
            case "ACCEPTED", "APPROVED", "KABUL", "SUCCESS", "SENT", "COMPLETED" -> "ACCEPTED";
            case "REJECTED", "RED", "REDDEDILDI", "FAILED", "ERROR" -> "REJECTED";
            case "PARTIAL", "KISMEN", "PARTIALLYACCEPTED" -> "PARTIAL";
            default -> "PENDING";
        };
    }

    private static String extractLocalId(String ublXml, DocumentKind kind) {
        Matcher m = Pattern.compile("<cbc:ID>([^<]+)</cbc:ID>").matcher(ublXml);
        if (m.find()) {
            return m.group(1);
        }
        return (kind == DocumentKind.DESPATCH_ADVICE ? "DA-" : "INV-") + System.currentTimeMillis();
    }

    private static String faultOf(String body) {
        return body == null ? null : firstGroup(FAULT, body);
    }

    private static String firstGroup(Pattern p, String body) {
        if (body == null) {
            return null;
        }
        Matcher m = p.matcher(body);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String xmlEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 2000 ? s.substring(0, 2000) + "…" : s;
    }
}
