package com.serp.service.einvoice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" + "Tüm e-Dönüşüm Modülleri" talimatları. e-Fatura / e-Arşiv / e-İrsaliye /
 * e-SMM / e-Müstahsil için tek giriş noktası. Yapılandırma {@code integration_configs}
 * (category=E_TRANSFORMATION, aktif) satırından okunur; provider'a göre GENERIC (ham HTTP POST) ya
 * da UYUMSOFT (SOAP + belge-tipi bazlı endpoint) yoluna gidilir. JDK {@link HttpClient} (yeni
 * bağımlılık YOK). Sonuç ÇAĞIRANA raporlanır (belge durumu buna göre güncellenir).
 */
@Component
public class EInvoiceIntegratorClient {

    private static final Logger log = LoggerFactory.getLogger(EInvoiceIntegratorClient.class);

    public enum DocumentKind {
        SALES_INVOICE("/invoices"),
        PURCHASE_INVOICE("/invoices"),
        DESPATCH_ADVICE("/despatch-advices"),
        E_SMM("/smm"),
        E_MUSTAHSIL("/mustahsil");

        final String pathSuffix;

        DocumentKind(String pathSuffix) {
            this.pathSuffix = pathSuffix;
        }
    }

    public static final String NOT_CONFIGURED_MSG =
            "e-Dönüşüm entegratörü yapılandırılmadı - Sistem > Entegrasyonlar ekranından aktif bir "
                    + "e-Dönüşüm entegratörü (adres + gerekiyorsa API anahtarı / kullanıcı-şifre) tanımlanmadan işlem yapılamaz.";

    /** Gönderim sonucu + (varsa) GİB zarf bilgisi. */
    public record IntegratorSendResult(boolean success, Integer httpStatus, String responseBody, String errorMessage,
            String ettn, String envelopeId, String gibDocumentNumber, Integer gibStatusCode) {
        public IntegratorSendResult(boolean success, Integer httpStatus, String responseBody, String errorMessage) {
            this(success, httpStatus, responseBody, errorMessage, null, null, null, null);
        }
        public static IntegratorSendResult notConfigured() {
            return new IntegratorSendResult(false, null, null, NOT_CONFIGURED_MSG);
        }
    }

    /**
     * Sorgu sonucu. {@code status}: {@code ACCEPTED} / {@code REJECTED} / {@code PENDING} - çağıran
     * bunu kendi iş durumuna çevirir. {@code gibStatusCode} ham GİB kodu (1300/1200/1163...).
     */
    public record IntegratorQueryResult(boolean success, String status, String errorMessage,
            Integer gibStatusCode, String envelopeId, String gibDocumentNumber, String rawMessage) {
        public IntegratorQueryResult(boolean success, String status, String errorMessage) {
            this(success, status, errorMessage, null, null, null, null);
        }
        public static IntegratorQueryResult notConfigured() {
            return new IntegratorQueryResult(false, null, NOT_CONFIGURED_MSG);
        }
    }

    /** Uyumsoft/GİB'in resmi çıktısı: imzalı UBL + XSLT ile üretilmiş HTML. */
    public record OfficialOutput(boolean success, String signedUblXml, String officialHtml, String errorMessage) {
        public static OfficialOutput unavailable(String msg) {
            return new OfficialOutput(false, null, null, msg);
        }
    }

    private record Config(String baseUrl, String apiKey, int timeoutMs, boolean testMode) {}

    private final IntegrationConfigService integrationConfigService;
    private final UyumsoftEInvoiceClient uyumsoftClient;
    private final ObjectMapper objectMapper;
    private final com.serp.service.integration.IntegrationExecutor integrationExecutor;

    public EInvoiceIntegratorClient(IntegrationConfigService integrationConfigService,
            UyumsoftEInvoiceClient uyumsoftClient, ObjectMapper objectMapper,
            com.serp.service.integration.IntegrationExecutor integrationExecutor) {
        this.integrationConfigService = integrationConfigService;
        this.uyumsoftClient = uyumsoftClient;
        this.objectMapper = objectMapper;
        this.integrationExecutor = integrationExecutor;
    }

    private IntegrationContext activeContext(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.E_TRANSFORMATION).orElse(null);
    }

    public String activeProviderCode(Long companyId) {
        IntegrationContext ctx = activeContext(companyId);
        return ctx == null ? null : ctx.providerCode();
    }

    private Config readConfig(IntegrationContext ctx) {
        if (ctx == null) {
            return new Config("", "", 15000, true);
        }
        return new Config(ctx.get("baseUrl", ""), ctx.get("apiKey", ""),
                ctx.getInt("timeoutMs", 15000), ctx.testMode());
    }

    // ── geriye-uyumlu imza (profil bilinmiyor) ──
    public IntegratorSendResult send(Long companyId, DocumentKind kind, String xmlBody) {
        return send(companyId, kind, null, xmlBody);
    }

    /**
     * bkz. "Tüm e-Dönüşüm Modülleri" 3 - belge tipi + {@code profileType} (EARSIV/TEMELFATURA...)
     * ile Uyumsoft tarafında dinamik endpoint + operasyon seçilir.
     */
    public IntegratorSendResult send(Long companyId, DocumentKind kind, String profileType, String xmlBody) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return IntegratorSendResult.notConfigured();
        }
        long t0 = System.nanoTime();
        IntegratorSendResult r = sendInternal(ctx, kind, profileType, xmlBody);
        // UYUMSOFT kendi SOAP istek/yanıtını UyumsoftEInvoiceClient içinde loglar; burada yalnız GENERIC.
        if (!UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            integrationExecutor.logCall(ctx, "SEND_" + kind.name(), xmlBody, r.responseBody(),
                    r.httpStatus(), r.success(), r.errorMessage(), elapsedMs(t0));
        }
        return r;
    }

    private IntegratorSendResult sendInternal(IntegrationContext ctx, DocumentKind kind, String profileType,
            String xmlBody) {
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.send(ctx, kind, profileType, xmlBody);
        }
        Config config = readConfig(ctx);
        if (config.baseUrl() == null || config.baseUrl().isBlank()) {
            return IntegratorSendResult.notConfigured();
        }
        String url = joinUrl(config.baseUrl(), kind.pathSuffix);

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(config.timeoutMs())).build();
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(config.timeoutMs()))
                .header("Content-Type", "application/xml; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(xmlBody, java.nio.charset.StandardCharsets.UTF_8));
        authorize(requestBuilder, config);

        try {
            HttpResponse<String> response = client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
            boolean success = response.statusCode() >= 200 && response.statusCode() < 300;
            if (!success) {
                log.warn("e-Dönüşüm entegratörü basarisiz yanit döndü: url={} status={}", url, response.statusCode());
            }
            return new IntegratorSendResult(
                    success, response.statusCode(), response.body(),
                    success ? null : "Entegrator HTTP " + response.statusCode() + " döndü: " + trim(response.body()));
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("e-Dönüşüm entegratörüne erişilemedi: url={} hata={}", url, e.toString());
            return new IntegratorSendResult(false, null, null, "Entegratöre erişilemedi: " + detail(e));
        }
    }

    /**
     * bkz. "Tüm e-Dönüşüm Modülleri" 2.B "Durum Sorgula" KRİTİK DÜZELTME - GİB koduna göre
     * ACCEPTED/REJECTED/PENDING döner ({@link GibStatusMapper}); {@code identifier} = ETTN.
     */
    public IntegratorQueryResult query(Long companyId, DocumentKind kind, String identifier) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return IntegratorQueryResult.notConfigured();
        }
        long t0 = System.nanoTime();
        IntegratorQueryResult r = queryInternal(ctx, kind, identifier);
        if (!UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            integrationExecutor.logCall(ctx, "QUERY_" + kind.name(), "id=" + identifier, r.rawMessage(),
                    r.gibStatusCode(), r.success(), r.errorMessage(), elapsedMs(t0));
        }
        return r;
    }

    /** Gelen ticari faturaya alıcı yanıtı (Kabul/Red). Entegratör tanımlı değilse {@code notConfigured}, Uyumsoft dışı
     * sağlayıcıda desteklenmediği bildirilir; çağıran yerel işlemi bunun sonucuna göre sürdürür. */
    public IntegratorSendResult respondToInvoice(Long companyId, String invoiceId, boolean approved, String reason) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return IntegratorSendResult.notConfigured();
        }
        if (!UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return new IntegratorSendResult(false, null, null, "Bu entegratör alıcı yanıtı göndermeyi desteklemiyor.");
        }
        return uyumsoftClient.sendDocumentResponse(ctx, invoiceId, approved ? "Approved" : "Declined", reason);
    }

    /** Gelen e-İrsaliyeye alıcı yanıtı (kabul/kısmi kabul/red); {@link #respondToInvoice} ile aynı tanımsız/desteklenmez davranışı. */
    public IntegratorSendResult respondToDespatch(Long companyId, String inboxDespatchId, String localId, String note,
            java.time.LocalDateTime actualDelivery, java.util.List<UyumsoftEInvoiceClient.ReceiptLine> lines) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return IntegratorSendResult.notConfigured();
        }
        if (!UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return new IntegratorSendResult(false, null, null, "Bu entegratör alıcı yanıtı göndermeyi desteklemiyor.");
        }
        return uyumsoftClient.sendReceiptAdvice(ctx, inboxDespatchId, localId, note, actualDelivery, lines);
    }

    private static int elapsedMs(long startNanos) {
        return (int) ((System.nanoTime() - startNanos) / 1_000_000);
    }

    private IntegratorQueryResult queryInternal(IntegrationContext ctx, DocumentKind kind, String identifier) {
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.query(ctx, kind, identifier);
        }
        Config config = readConfig(ctx);
        if (config.baseUrl() == null || config.baseUrl().isBlank()) {
            return IntegratorQueryResult.notConfigured();
        }
        String url = joinUrl(config.baseUrl(), kind.pathSuffix) + "/" + identifier + "/status";

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(config.timeoutMs())).build();
        HttpRequest.Builder requestBuilder =
                HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofMillis(config.timeoutMs())).GET();
        authorize(requestBuilder, config);

        try {
            HttpResponse<String> response = client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return new IntegratorQueryResult(
                        false, null, "Entegratör HTTP " + response.statusCode() + " döndü: " + trim(response.body()));
            }
            JsonNode node = objectMapper.readTree(response.body());
            Integer gibCode = node.hasNonNull("gibStatusCode") ? node.get("gibStatusCode").asInt()
                    : (node.hasNonNull("code") ? node.get("code").asInt() : null);
            String statusText = node.hasNonNull("status") ? node.get("status").asText() : null;
            String envelopeId = node.hasNonNull("envelopeId") ? node.get("envelopeId").asText() : null;
            String gibNo = node.hasNonNull("gibDocumentNumber") ? node.get("gibDocumentNumber").asText()
                    : (node.hasNonNull("documentNumber") ? node.get("documentNumber").asText() : null);
            if (gibCode == null && (statusText == null || statusText.isBlank())) {
                return new IntegratorQueryResult(false, null,
                        "Entegratör yanıtında durum alanı yok: " + trim(response.body()));
            }
            String mapped = GibStatusMapper.combined(gibCode, statusText);
            return new IntegratorQueryResult(true, mapped, null, gibCode, envelopeId, gibNo, statusText);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("e-Dönüşüm Sorgula sırasında entegratöre erişilemedi: url={} hata={}", url, e.toString());
            return new IntegratorQueryResult(false, null, "Entegratöre erişilemedi: " + detail(e));
        }
    }

    /**
     * bkz. "Tüm e-Dönüşüm Modülleri" 2.B "e-Belge Gör" / "XML İndir" - GİB onayından sonra
     * entegratörden imzalı UBL + resmi XSLT HTML çeker. GENERIC provider veya operasyon
     * yapılandırılmamışsa {@link OfficialOutput#unavailable} döner (çağıran yerel şablona düşer).
     */
    public OfficialOutput fetchOfficialOutput(Long companyId, DocumentKind kind, String ettn) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return OfficialOutput.unavailable(NOT_CONFIGURED_MSG);
        }
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.fetchOfficialOutput(ctx, kind, ettn);
        }
        return OfficialOutput.unavailable("Bu sağlayıcı (GENERIC) resmi XSLT çıktısı sağlamaz - yerel şablon kullanılır.");
    }

    // ─────────────────────────────── GELEN KUTUSU (PROGRESS madde 156) ───────────────────────────────

    /**
     * bkz. PROGRESS madde 156 - entegratör gelen kutusundaki (bize gelen) belge kimlikleri.
     * {@code kind}: {@link DocumentKind#PURCHASE_INVOICE} (e-Fatura/e-Arşiv) veya
     * {@link DocumentKind#DESPATCH_ADVICE} (e-İrsaliye). Yapılandırma yoksa boş liste.
     */
    public java.util.List<String> fetchInboxUuids(Long companyId, DocumentKind kind, java.time.LocalDate since) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return java.util.List.of();
        }
        DocumentKind normalized = kind == DocumentKind.DESPATCH_ADVICE
                ? DocumentKind.DESPATCH_ADVICE
                : DocumentKind.SALES_INVOICE;
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.listInboxUuids(ctx, normalized, since);
        }
        Config config = readConfig(ctx);
        if (config.baseUrl() == null || config.baseUrl().isBlank()) {
            return java.util.List.of();
        }
        String suffix = kind == DocumentKind.DESPATCH_ADVICE ? "/despatch-advices/inbox" : "/invoices/inbox";
        String url = joinUrl(config.baseUrl(), suffix)
                + (since != null ? "?since=" + since : "");
        try {
            HttpResponse<String> resp = genericGet(url, config);
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("GENERIC gelen kutusu HTTP {}: {}", resp.statusCode(), trim(resp.body()));
                return java.util.List.of();
            }
            JsonNode root = objectMapper.readTree(resp.body());
            JsonNode arr = root.isArray() ? root : root.path("items");
            java.util.List<String> out = new java.util.ArrayList<>();
            for (JsonNode n : arr) {
                String uuid = n.isTextual() ? n.asText()
                        : firstNonBlank(n.path("uuid").asText(null), n.path("ettn").asText(null),
                                n.path("id").asText(null));
                if (uuid != null && !uuid.isBlank()) {
                    out.add(uuid.trim());
                }
            }
            return out;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("GENERIC gelen kutusu listesi alınamadı: {}", detail(e));
            return java.util.List.of();
        }
    }

    /** bkz. PROGRESS madde 156 - tek bir gelen belgenin imzalı UBL XML'i. */
    public String fetchInboxXml(Long companyId, DocumentKind kind, String uuid) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            throw new com.serp.service.BusinessRuleViolationException(NOT_CONFIGURED_MSG);
        }
        DocumentKind normalized = kind == DocumentKind.DESPATCH_ADVICE
                ? DocumentKind.DESPATCH_ADVICE
                : DocumentKind.SALES_INVOICE;
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.getInboxDocumentXml(ctx, normalized, uuid);
        }
        Config config = readConfig(ctx);
        String suffix = kind == DocumentKind.DESPATCH_ADVICE ? "/despatch-advices/inbox/" : "/invoices/inbox/";
        String url = joinUrl(config.baseUrl(), suffix) + uuid;
        try {
            HttpResponse<String> resp = genericGet(url, config);
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new com.serp.service.BusinessRuleViolationException(
                        "Entegratör gelen belge (" + uuid + ") HTTP " + resp.statusCode());
            }
            String body = resp.body();
            if (body != null && body.trim().startsWith("<")) {
                return body;
            }
            JsonNode node = objectMapper.readTree(body);
            String xml = firstNonBlank(node.path("ublXml").asText(null), node.path("xml").asText(null),
                    node.path("content").asText(null));
            if (xml == null || xml.isBlank()) {
                throw new com.serp.service.BusinessRuleViolationException(
                        "Entegratör yanıtında UBL XML bulunamadı: " + uuid);
            }
            return xml;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new com.serp.service.BusinessRuleViolationException(
                    "Entegratöre erişilemedi: " + detail(e));
        }
    }

    /** bkz. PROGRESS madde 156 - gelen belgeyi entegratörde "alındı/işlendi" işaretle (best-effort). */
    public void markInboxProcessed(Long companyId, DocumentKind kind, String uuid) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return;
        }
        DocumentKind normalized = kind == DocumentKind.DESPATCH_ADVICE
                ? DocumentKind.DESPATCH_ADVICE
                : DocumentKind.SALES_INVOICE;
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            uyumsoftClient.markInboxProcessed(ctx, normalized, uuid);
            return;
        }
        Config config = readConfig(ctx);
        if (config.baseUrl() == null || config.baseUrl().isBlank()) {
            return;
        }
        String suffix = kind == DocumentKind.DESPATCH_ADVICE
                ? "/despatch-advices/inbox/" : "/invoices/inbox/";
        String url = joinUrl(config.baseUrl(), suffix) + uuid + "/mark-processed";
        try {
            HttpClient client =
                    HttpClient.newBuilder().connectTimeout(Duration.ofMillis(config.timeoutMs())).build();
            HttpRequest.Builder rb = HttpRequest.newBuilder().uri(URI.create(url))
                    .timeout(Duration.ofMillis(config.timeoutMs()))
                    .POST(HttpRequest.BodyPublishers.noBody());
            authorize(rb, config);
            client.send(rb.build(), HttpResponse.BodyHandlers.discarding());
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("GENERIC gelen kutusu 'işlendi' işaretleme hatası ({}): {}", uuid, detail(e));
        }
    }

    private HttpResponse<String> genericGet(String url, Config config) throws IOException, InterruptedException {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(config.timeoutMs())).build();
        HttpRequest.Builder rb = HttpRequest.newBuilder().uri(URI.create(url))
                .timeout(Duration.ofMillis(config.timeoutMs()))
                .header("Accept", "application/json, application/xml, text/xml").GET();
        authorize(rb, config);
        return client.send(rb.build(), HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static String firstNonBlank(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isBlank() && !"null".equals(v)) {
                return v;
            }
        }
        return null;
    }

    private static void authorize(HttpRequest.Builder requestBuilder, Config config) {
        if (config.apiKey() != null && !config.apiKey().isBlank()) {
            requestBuilder.header("Authorization", "Bearer " + config.apiKey());
        }
        if (config.testMode()) {
            requestBuilder.header("X-Integrator-Test-Mode", "true");
        }
    }

    private static String joinUrl(String baseUrl, String suffix) {
        String url = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return url + suffix;
    }

    private static String detail(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }

    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 500 ? s.substring(0, 500) + "…" : s;
    }
}
