package com.serp.service.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationResult;
import com.serp.service.integration.UrlSafety;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.1 - iyzico REST istemcisi. Kimlik doğrulama
 * (IYZWSv2 / HMAC-SHA256), bağlantı testi ve genel imzalı çağrı ({@link #call}) vardır; Checkout Form başlat/sorgula
 * {@code StorePaymentService}'tedir, iptal/iade ve webhook S7'de eklenir. Anahtarlar koda gömülmez:
 * Entegrasyon Merkezi'ndeki şifreli yapılandırmadan {@link IntegrationContext} ile gelir.
 */
@Component
public class IyzicoClient {

    public static final String PROVIDER_CODE = "IYZICO";
    public static final String LIVE_URL = "https://api.iyzipay.com";
    public static final String SANDBOX_URL = "https://sandbox-api.iyzipay.com";
    static final String SANDBOX_KEY_PREFIX = "sandbox-";

    private static final Logger log = LoggerFactory.getLogger(IyzicoClient.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    /** iyzico imza/yetki hata kodları (1000-1009: geçersiz imza, API bilgisi/işyeri bulunamadı, başlık eksik...). */
    private static final int AUTH_ERROR_MIN = 1000;
    private static final int AUTH_ERROR_MAX = 1009;
    /** Kimlik doğrulaması gerektiren, yan etkisiz sorgu: sandbox test kartı (Akbank) BIN'i. */
    private static final String BIN_CHECK_PATH = "/payment/bin/check";
    private static final String BIN_CHECK_BODY =
            "{\"locale\":\"tr\",\"conversationId\":\"serp-healthcheck\",\"binNumber\":\"589004\"}";

    /** Test Modu açıksa sandbox, kapalıysa canlı adres; Taban Adres doluysa o kullanılır. */
    static String baseUrl(IntegrationContext ctx) {
        String custom = ctx.get("baseUrl", "").trim();
        if (!custom.isEmpty()) {
            return custom.endsWith("/") ? custom.substring(0, custom.length() - 1) : custom;
        }
        return ctx.testMode() ? SANDBOX_URL : LIVE_URL;
    }

    /** {@code IYZWSv2 base64("apiKey:..&randomKey:..&signature:" + hex(HMAC-SHA256(secret, randomKey+path+body)))}. */
    static String authorization(String apiKey, String secretKey, String randomKey, String path, String body) {
        String signature = hmacSha256Hex(secretKey, randomKey + path + body);
        String raw = "apiKey:" + apiKey + "&randomKey:" + randomKey + "&signature:" + signature;
        return "IYZWSv2 " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** Checkout Form webhook imzası (X-IYZ-SIGNATURE-V3): HMAC-SHA256(secret, secret + olay tipi + ödeme no + token + konuşma no + durum) hex. */
    public static String webhookSignatureV3(String secret, String eventType, String paymentId, String token, String conversationId, String status) {
        return hmacSha256Hex(secret, secret + eventType + paymentId + token + conversationId + status);
    }

    static String hmacSha256Hex(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 kullanılamıyor", e);
        }
    }

    /** İstek başına benzersiz değer (iyzico: x-iyzi-rnd). */
    static String randomKey() {
        return System.currentTimeMillis() + String.format("%09d", RANDOM.nextInt(1_000_000_000));
    }

    public IntegrationResult healthCheck(IntegrationContext ctx) {
        String apiKey = ctx.get("apiKey", "").trim();
        String secretKey = ctx.get("secretKey", "").trim();
        if (apiKey.isEmpty() || secretKey.isEmpty()) {
            return IntegrationResult.notConfigured("iyzico API Key / Secret Key girilmedi.");
        }
        // Adres elle verilmediyse anahtar ortamı Test Modu ile uyuşmalı (sandbox anahtarı 'sandbox-' önekli);
        // aksi halde iyzico yalnızca "Geçersiz imza" döner ve neden anlaşılmaz.
        if (ctx.get("baseUrl", "").isBlank() && ctx.testMode() != apiKey.startsWith(SANDBOX_KEY_PREFIX)) {
            return IntegrationResult.notConfigured(ctx.testMode()
                    ? "Test Modu açık: sandbox anahtarı ('sandbox-' önekli) girin; canlı anahtar için Test Modu'nu kapatın."
                    : "Test Modu kapalı (canlı): canlı anahtarı girin; sandbox anahtarı için Test Modu'nu açın.");
        }
        String base = baseUrl(ctx);
        try {
            UrlSafety.assertAllowed(base);
        } catch (BusinessRuleViolationException e) {
            return IntegrationResult.failed(null, null, e.getMessage());
        }
        HttpResponse<String> r;
        try {
            r = send(ctx, base, BIN_CHECK_PATH, BIN_CHECK_BODY);
        } catch (Exception e) {
            log.warn("iyzico bağlantı testi başarısız ({}): {}", base, e.toString());
            return IntegrationResult.unreachable("iyzico adresine (" + base + ") erişilemedi: " + reason(e));
        }
        return interpret(r.statusCode(), r.body(), base);
    }

    private static HttpResponse<String> send(IntegrationContext ctx, String base, String path, String body) throws Exception {
        int timeoutMs = ctx.getInt("timeoutMs", 30000);
        String random = randomKey();
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(base + path))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("x-iyzi-rnd", random)
                .header("Authorization", authorization(ctx.get("apiKey", "").trim(), ctx.get("secretKey", "").trim(), random, path, body))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofMillis(timeoutMs)).build()
                .send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * Ödeme çağrısı (Checkout Form başlat/sorgula): imzalı POST, iyzico yanıt gövdesi JSON olarak döner (iş hatası dahil - {@code status} alanına bakılır).
     * Ağ/biçim hatasında anahtar ve gövde içeren hiçbir şey mesaja konmaz; gövde (kart sahibi/TCKN içerebilir) loglanmaz.
     */
    public JsonNode call(IntegrationContext ctx, String path, String body) {
        if (ctx.get("apiKey", "").isBlank() || ctx.get("secretKey", "").isBlank()) {
            throw new BusinessRuleViolationException("Ödeme altyapısı yapılandırılmamış.");
        }
        String base = baseUrl(ctx);
        UrlSafety.assertAllowed(base);
        try {
            JsonNode node = parse(send(ctx, base, path, body).body());
            if (node == null) {
                throw new BusinessRuleViolationException("Ödeme sağlayıcısından geçersiz yanıt alındı.");
            }
            return node;
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            log.warn("iyzico çağrısı başarısız ({}{}): {}", base, path, reason(e));
            throw new BusinessRuleViolationException("Ödeme sağlayıcısına ulaşılamadı; lütfen tekrar deneyin.");
        }
    }

    static IntegrationResult interpret(int status, String body, String base) {
        JsonNode node = parse(body);
        String result = node == null ? "" : node.path("status").asText("");
        if ("success".equalsIgnoreCase(result)) {
            return new IntegrationResult("HEALTHY", status, clip(body),
                    "iyzico API'sine erişildi ve imza doğrulandı (" + base + ").");
        }
        int code = node == null ? -1 : node.path("errorCode").asInt(-1);
        String message = node == null ? "HTTP " + status : node.path("errorMessage").asText("HTTP " + status);
        if (code >= AUTH_ERROR_MIN && code <= AUTH_ERROR_MAX) {
            return new IntegrationResult("AUTH_ERROR", status, clip(body), "iyzico kimlik doğrulamayı reddetti (" + code + ": "
                    + message + "). API Key / Secret Key'i ve ortamı (sandbox/canlı) kontrol edin.");
        }
        return IntegrationResult.failed(status, clip(body), "iyzico beklenmeyen yanıt verdi (HTTP " + status + "): " + message);
    }

    private static JsonNode parse(String body) {
        try {
            return body == null || body.isBlank() ? null : JSON.readTree(body);
        } catch (Exception e) {
            return null;
        }
    }

    private static String clip(String s) {
        return s == null || s.length() <= 2000 ? s : s.substring(0, 2000);
    }

    /** JDK HttpClient DNS/bağlantı hatasını çoğu zaman mesajsız sarar - sebep zincirine bak. */
    private static String reason(Exception e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException) {
                return "sunucu adı çözülemedi (DNS) '" + t.getMessage() + "'";
            }
            if (t instanceof java.net.http.HttpTimeoutException) {
                return "zaman aşımı";
            }
        }
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
