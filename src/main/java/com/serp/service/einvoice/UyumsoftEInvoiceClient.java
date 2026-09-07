package com.serp.service.einvoice;

import com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorQueryResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorSendResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.OfficialOutput;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" + "Tüm e-Dönüşüm Modülleri" talimatları - Uyumsoft e-Fatura / e-Arşiv /
 * e-İrsaliye / e-SMM / e-Müstahsil SOAP entegratörü. SOAP 1.1 + WS-Security {@code UsernameToken};
 * UBL-TR belge <b>ZIP (PKZip)</b> + Base64 ile sarılır (GZIP DEĞİL); JDK {@link HttpClient} (yeni
 * bağımlılık YOK).
 *
 * <p><b>Belge tipine göre dinamik endpoint + operasyon (talimat 3):</b>
 * <ul>
 *   <li>e-Fatura → {@code baseUrl + basicIntegrationPath} · {@code SendInvoice}</li>
 *   <li>e-Arşiv (profil EARSIV) → {@code baseUrl + eArchivePath} · {@code SaveEArchiveInvoice}</li>
 *   <li>e-İrsaliye → {@code baseUrl + basicIntegrationPath} · {@code SendDespatchAdvice}</li>
 *   <li>e-SMM / e-Müstahsil → {@code baseUrl + eSmmPath} · {@code eSmmOperation} (boşsa BasicIntegration/SendInvoice fallback)</li>
 * </ul>
 *
 * <p>Operasyon payload alan adları Uyumsoft BasicIntegration/EArchive arayüzüne göredir; kurulum
 * dokümanınızdaki WSDL ile küçük farklar olursa yalnız SOAP gövde metni güncellenir.
 */
@Component
public class UyumsoftEInvoiceClient {

    public static final String PROVIDER_CODE = "UYUMSOFT";
    public static final String DEFAULT_BASE_URL = "https://efaturatest.uyumsoft.com.tr";
    public static final String DEFAULT_BASIC_PATH = "/Services/BasicIntegrationServer.svc";
    public static final String DEFAULT_EARCHIVE_PATH = "/Services/EArchiveServer.svc";

    private static final Logger log = LoggerFactory.getLogger(UyumsoftEInvoiceClient.class);
    private static final String NS = "http://tempuri.org/";
    private static final Pattern FAULT = Pattern.compile(
            "(?s)<(?:\\w+:)?Fault>.*?<(?:\\w+:)?(?:faultstring|Text|Reason)[^>]*>(.*?)</");
    private static final Pattern SEND_OK = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:IsSucceded|IsSuccess|Succeeded|IsSuccessful)>\\s*(true|false)\\s*</");
    private static final Pattern ENVELOPE_ID = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:EnvelopeUUID|EnvelopeId|EnvelopeUuid|ZarfUUID)>\\s*([0-9a-fA-F-]{8,})\\s*</");
    private static final Pattern GIB_DOC_NO = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:InvoiceNumber|DocumentNumber|GibDocumentNumber|Id)>\\s*([A-Z]{2,4}\\d{10,})\\s*</");
    private static final Pattern GIB_CODE = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:StatusCode|GibStatusCode|Code|EnvelopeStatusCode)>\\s*(\\d{3,4})\\s*</");
    private static final Pattern STATE_TEXT = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:State|Status|InvoiceStatus|EnvelopeStatus|StatusDescription)>\\s*([^<]+?)\\s*</");
    private static final Pattern MESSAGE = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:Message|Description|ExplanationText|StatusDescription)>(.*?)</");
    private static final Pattern SIGNED_XML = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:SignedXml|DocumentXml|UblXml|Content|Data)>(.*?)</");
    private static final Pattern HTML_OUT = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:Html|HtmlContent|PrintHtml|DocumentHtml)>(.*?)</");

    // ── EInvoiceIntegratorClient'ın çağırdığı yüzey ──

    public IntegratorSendResult send(IntegrationContext ctx, DocumentKind kind, String profileType, String ublXml) {
        String profile = (profileType == null || profileType.isBlank()) ? profileFromUbl(ublXml) : profileType;
        Route route = routeFor(ctx, kind, profile);
        String localId = extractLocalId(ublXml, kind);
        String zipB64;
        try {
            zipB64 = zipBase64(localId + ".xml", ublXml);
        } catch (Exception e) {
            return new IntegratorSendResult(false, null, null, "Belge zip'lenemedi: " + e.getMessage());
        }
        String body = """
                <tem:%s>
                  <tem:documentData>
                    <tem:FileName>%s.xml</tem:FileName>
                    <tem:BinaryData>%s</tem:BinaryData>
                    <tem:DataFormat>UBL_TR</tem:DataFormat>
                    <tem:CompressionType>ZIP</tem:CompressionType>
                  </tem:documentData>
                  <tem:localReferenceId>%s</tem:localReferenceId>
                </tem:%s>
                """.formatted(route.operation, xmlEscape(localId), zipB64, xmlEscape(localId), route.operation);

        HttpResponse<String> resp = call(ctx, route, body);
        if (resp == null) {
            return new IntegratorSendResult(false, null, null, "Uyumsoft servisine erişilemedi (" + route.url + ").");
        }
        String fault = faultOf(resp.body());
        if (fault != null || resp.statusCode() >= 400) {
            return new IntegratorSendResult(false, resp.statusCode(), clip(resp.body()),
                    "Uyumsoft: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        Matcher ok = SEND_OK.matcher(resp.body());
        boolean success = !ok.find() || "true".equalsIgnoreCase(ok.group(1));
        String msg = firstGroup(MESSAGE, resp.body());
        return new IntegratorSendResult(success, resp.statusCode(), clip(resp.body()),
                success ? null : "Uyumsoft belgeyi kabul etmedi: " + (msg != null ? msg : "bilinmeyen"),
                localId, firstGroup(ENVELOPE_ID, resp.body()), firstGroup(GIB_DOC_NO, resp.body()),
                parseInt(firstGroup(GIB_CODE, resp.body())));
    }

    public IntegratorQueryResult query(IntegrationContext ctx, DocumentKind kind, String ettn) {
        Route route = routeFor(ctx, kind, null);
        String op = ctx.get("queryOperation", "GetInvoiceStatus");
        String body = """
                <tem:%s>
                  <tem:parameters>
                    <tem:LocalReferenceId>%s</tem:LocalReferenceId>
                    <tem:Uuid>%s</tem:Uuid>
                  </tem:parameters>
                </tem:%s>
                """.formatted(op, xmlEscape(ettn), xmlEscape(ettn), op);

        HttpResponse<String> resp = call(ctx, route.withOperation(op), body);
        if (resp == null) {
            return new IntegratorQueryResult(false, null, "Uyumsoft servisine erişilemedi.");
        }
        String fault = faultOf(resp.body());
        if (fault != null || resp.statusCode() >= 400) {
            return new IntegratorQueryResult(false, null,
                    "Uyumsoft: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        Integer gibCode = parseInt(firstGroup(GIB_CODE, resp.body()));
        String stateText = firstGroup(STATE_TEXT, resp.body());
        if (gibCode == null && (stateText == null || stateText.isBlank())) {
            return new IntegratorQueryResult(false, null, "Uyumsoft yanıtında durum alanı bulunamadı: " + clip(resp.body()));
        }
        String mapped = GibStatusMapper.combined(gibCode, stateText);
        return new IntegratorQueryResult(true, mapped, null, gibCode,
                firstGroup(ENVELOPE_ID, resp.body()), firstGroup(GIB_DOC_NO, resp.body()),
                firstGroup(MESSAGE, resp.body()) != null ? firstGroup(MESSAGE, resp.body()) : stateText);
    }

    /** bkz. talimat 2.B - GİB onaylı belgenin imzalı UBL + resmi XSLT HTML çıktısı. */
    public OfficialOutput fetchOfficialOutput(IntegrationContext ctx, DocumentKind kind, String ettn) {
        String op = ctx.get("officialOutputOperation", "");
        if (op.isBlank()) {
            return OfficialOutput.unavailable(
                    "Resmi çıktı operasyonu yapılandırılmadı (Sistem > Entegrasyonlar → Uyumsoft → 'Resmi Çıktı Operasyonu'). "
                            + "Yerel şablon kullanılır.");
        }
        Route route = routeFor(ctx, kind, null).withOperation(op);
        String body = """
                <tem:%s>
                  <tem:parameters>
                    <tem:LocalReferenceId>%s</tem:LocalReferenceId>
                    <tem:Uuid>%s</tem:Uuid>
                    <tem:IncludeHtml>true</tem:IncludeHtml>
                    <tem:IncludeSignedXml>true</tem:IncludeSignedXml>
                  </tem:parameters>
                </tem:%s>
                """.formatted(op, xmlEscape(ettn), xmlEscape(ettn), op);

        HttpResponse<String> resp = call(ctx, route, body);
        if (resp == null) {
            return OfficialOutput.unavailable("Uyumsoft servisine erişilemedi.");
        }
        String fault = faultOf(resp.body());
        if (fault != null || resp.statusCode() >= 400) {
            return OfficialOutput.unavailable("Uyumsoft: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        String signed = decodeMaybeBase64(firstGroup(SIGNED_XML, resp.body()));
        String html = decodeMaybeBase64(firstGroup(HTML_OUT, resp.body()));
        if (signed == null && html == null) {
            return OfficialOutput.unavailable("Uyumsoft yanıtında imzalı XML / HTML bulunamadı.");
        }
        return new OfficialOutput(true, signed, html, null);
    }

    /** bkz. IntegrationProviderHandler.healthCheck. */
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        if (ctx.get("username", "").isBlank() || ctx.get("password", "").isBlank()) {
            return IntegrationResult.notConfigured("Uyumsoft kullanıcı adı / şifre girilmedi.");
        }
        Route route = routeFor(ctx, DocumentKind.SALES_INVOICE, null).withOperation("GetInboxInvoiceList");
        String today = java.time.LocalDate.now().toString();
        String body = """
                <tem:GetInboxInvoiceList>
                  <tem:parameters>
                    <tem:StartDate>%sT00:00:00</tem:StartDate>
                    <tem:EndDate>%sT23:59:59</tem:EndDate>
                  </tem:parameters>
                </tem:GetInboxInvoiceList>
                """.formatted(today, today);

        HttpResponse<String> resp = call(ctx, route, body);
        if (resp == null) {
            return IntegrationResult.unreachable("Uyumsoft servisine (" + route.url + ") erişilemedi.");
        }
        String fault = faultOf(resp.body());
        boolean authLike = fault != null
                && fault.toLowerCase(java.util.Locale.ROOT).matches(".*(yetki|auth|credential|kullan|şifre|password|login).*");
        if (resp.statusCode() == 401 || resp.statusCode() == 403 || authLike) {
            return new IntegrationResult("AUTH_ERROR", resp.statusCode(), clip(resp.body()),
                    "Uyumsoft kimlik doğrulaması reddedildi: " + (fault != null ? fault : "HTTP " + resp.statusCode()));
        }
        if (fault != null) {
            log.info("Uyumsoft health-check SOAP fault (bağlantı sağlıklı): {}", fault);
            return new IntegrationResult("HEALTHY", resp.statusCode(), clip(resp.body()),
                    "Servise erişildi; operasyon yanıtı: " + fault);
        }
        if (resp.statusCode() < 500) {
            return new IntegrationResult("HEALTHY", resp.statusCode(), clip(resp.body()), null);
        }
        return new IntegrationResult("UNREACHABLE", resp.statusCode(), clip(resp.body()),
                "Uyumsoft HTTP " + resp.statusCode() + " döndü.");
    }

    // ── endpoint yönlendirme ──

    private record Route(String url, String interfaceName, String operation) {
        Route withOperation(String op) {
            return new Route(url, interfaceName, op);
        }
    }

    private Route routeFor(IntegrationContext ctx, DocumentKind kind, String profileType) {
        String base = trimSlash(ctx.get("baseUrl", DEFAULT_BASE_URL));
        String basicPath = ctx.get("basicIntegrationPath", DEFAULT_BASIC_PATH);
        String archivePath = ctx.get("eArchivePath", DEFAULT_EARCHIVE_PATH);
        boolean isEArchive = profileType != null && profileType.toUpperCase(java.util.Locale.ROOT).contains("ARSIV");

        if (isEArchive) {
            return new Route(base + archivePath, "IEArchiveIntegration", "SaveEArchiveInvoice");
        }
        return switch (kind) {
            case DESPATCH_ADVICE -> new Route(base + basicPath, "IBasicIntegration", "SendDespatchAdvice");
            case E_SMM, E_MUSTAHSIL -> {
                String smmPath = ctx.get("eSmmPath", "");
                String smmOp = ctx.get("eSmmOperation", "");
                if (!smmPath.isBlank() && !smmOp.isBlank()) {
                    yield new Route(base + smmPath, "ISmmIntegration", smmOp);
                }
                yield new Route(base + basicPath, "IBasicIntegration", "SendInvoice"); // fallback
            }
            default -> new Route(base + basicPath, "IBasicIntegration", "SendInvoice");
        };
    }

    // ── SOAP çekirdeği ──

    private HttpResponse<String> call(IntegrationContext ctx, Route route, String bodyXml) {
        int timeoutMs = ctx.getInt("timeoutMs", 30000);
        String envelope = envelope(ctx.get("username", ""), ctx.get("password", ""), bodyXml);
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(route.url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "text/xml; charset=UTF-8")
                    .header("SOAPAction", "\"" + NS + route.interfaceName + "/" + route.operation + "\"")
                    .POST(HttpRequest.BodyPublishers.ofString(envelope, StandardCharsets.UTF_8))
                    .build();
            return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("Uyumsoft SOAP çağrısı başarısız ({} {}): {}", route.operation, route.url, e.toString());
            return null;
        }
    }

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

    /** bkz. talimat 3 - GZIP DEĞİL, standart ZipOutputStream (PKZip): tek {@code name} girdili zip → Base64. */
    static String zipBase64(String entryName, String xml) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return Base64.getEncoder().encodeToString(bos.toByteArray());
    }

    private static String decodeMaybeBase64(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = xmlUnescape(s.trim());
        if (t.startsWith("<")) {
            return t; // zaten XML/HTML
        }
        try {
            byte[] dec = Base64.getMimeDecoder().decode(t.replaceAll("\\s", ""));
            return new String(dec, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return t;
        }
    }

    /** UBL-TR belgesindeki {@code <cbc:ProfileID>} (EARSIVFATURA / TEMELFATURA / TICARIFATURA / TEMELIRSALIYE). */
    static String profileFromUbl(String ublXml) {
        if (ublXml == null) {
            return null;
        }
        Matcher m = Pattern.compile("<cbc:ProfileID>\\s*([^<]+?)\\s*</cbc:ProfileID>").matcher(ublXml);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String extractLocalId(String ublXml, DocumentKind kind) {
        Matcher m = Pattern.compile("<cbc:ID>([^<]+)</cbc:ID>").matcher(ublXml);
        if (m.find()) {
            return m.group(1);
        }
        String pre = switch (kind) {
            case DESPATCH_ADVICE -> "IRS";
            case E_SMM -> "SMM";
            case E_MUSTAHSIL -> "MSM";
            default -> "FAT";
        };
        return pre + "-" + System.currentTimeMillis();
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

    private static Integer parseInt(String s) {
        if (s == null) {
            return null;
        }
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimSlash(String s) {
        String v = s == null || s.isBlank() ? DEFAULT_BASE_URL : s.trim();
        return v.endsWith("/") ? v.substring(0, v.length() - 1) : v;
    }

    private static String xmlEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String xmlUnescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static String clip(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 3000 ? s.substring(0, 3000) + "…" : s;
    }
}
