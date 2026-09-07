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
 * bkz. kullanicinin "GİB'e Gönder... UBL-TR XML... POST... HTTP 200/Success yanıtına göre...
 * güncellensin" (V65) ve devamındaki "E-DÖNÜŞÜM MİMARİSİ" + "Integration Hub" talimatları.
 * Taban adres / API anahtarı / zaman aşımı / test modu artık {@code integration_configs}
 * (category=E_TRANSFORMATION, aktif) satırından okunur ({@code IntegrationConfigService};
 * V146 ile E_INTEGRATION_* parametreleri buraya taşındı). JDK'nin kendi {@link HttpClient}'i
 * kullanılır (yeni kütüphane bağımlılığı YOK).
 * RabbitMqEventPublisher ile AYNI "best-effort, hatayı yut/logla, iş işlemini asla ACID-kirici
 * şekilde bozma" ilkesi burada da geçerli - fark şu ki burada sonuç (başarılı/başarısız)
 * ÇAĞIRANA dönük bir şekilde raporlanır, çünkü faturanın/irsaliyenin durumu bu sonuca göre
 * güncellenir.
 *
 * <p>{@code E_INTEGRATION_BASE_URL} boş ise (varsayılan, gerçek bir entegratör aboneliği
 * girilmediyse) hiçbir ağa çıkılmaz - doğrudan "yapılandırılmadı" başarısızlığı döner. Bu,
 * sessiz simülasyona (her zaman başarılı varsayma) BİLİNÇLİ olarak DÖNÜLMEDİĞİ anlamına gelir.
 */
@Component
public class EInvoiceIntegratorClient {

    private static final Logger log = LoggerFactory.getLogger(EInvoiceIntegratorClient.class);

    public enum DocumentKind {
        SALES_INVOICE("/invoices"),
        PURCHASE_INVOICE("/invoices"),
        DESPATCH_ADVICE("/despatch-advices");

        final String pathSuffix;

        DocumentKind(String pathSuffix) {
            this.pathSuffix = pathSuffix;
        }
    }

    private static final String NOT_CONFIGURED_MSG =
            "e-Dönüşüm entegratörü yapılandırılmadı - Sistem > Entegrasyonlar ekranından aktif bir "
                    + "e-Dönüşüm entegratörü (adres + gerekiyorsa API anahtarı) tanımlanmadan işlem yapılamaz.";

    public record IntegratorSendResult(boolean success, Integer httpStatus, String responseBody, String errorMessage) {
        public static IntegratorSendResult notConfigured() {
            return new IntegratorSendResult(false, null, null, NOT_CONFIGURED_MSG);
        }
    }

    /** bkz. kullanıcının E-Dönüşüm master promptu bölüm 4 - "[Sorgula]: Entegratörden belgenin
     * son UUID durumunu çeker". {@code status}: {@code ACCEPTED}/{@code REJECTED}/{@code
     * PARTIAL}/{@code PENDING} (entegratörün ham JSON yanıtındaki {@code status} alanı) -
     * çağıran (bkz. DeliveryNoteService#sorgula, SalesInvoiceService#sorgula) bunu kendi iş
     * durumuna çevirir. */
    public record IntegratorQueryResult(boolean success, String status, String errorMessage) {
        public static IntegratorQueryResult notConfigured() {
            return new IntegratorQueryResult(false, null, NOT_CONFIGURED_MSG);
        }
    }

    private record Config(String baseUrl, String apiKey, int timeoutMs, boolean testMode) {}

    private final IntegrationConfigService integrationConfigService;
    private final UyumsoftEInvoiceClient uyumsoftClient;
    private final ObjectMapper objectMapper;

    public EInvoiceIntegratorClient(IntegrationConfigService integrationConfigService,
            UyumsoftEInvoiceClient uyumsoftClient, ObjectMapper objectMapper) {
        this.integrationConfigService = integrationConfigService;
        this.uyumsoftClient = uyumsoftClient;
        this.objectMapper = objectMapper;
    }

    private IntegrationContext activeContext(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.E_TRANSFORMATION).orElse(null);
    }

    /**
     * bkz. "Integration Hub" talimatı - yapılandırma {@code integration_configs}
     * (category=E_TRANSFORMATION, aktif) satırından okunur; provider'a göre GENERIC (ham HTTP POST)
     * ya da UYUMSOFT (SOAP) yoluna gidilir. Sırlar at-rest AES-GCM şifreli.
     */
    private Config readConfig(IntegrationContext ctx) {
        if (ctx == null) {
            return new Config("", "", 15000, true);
        }
        return new Config(ctx.get("baseUrl", ""), ctx.get("apiKey", ""),
                ctx.getInt("timeoutMs", 15000), ctx.testMode());
    }

    public IntegratorSendResult send(Long companyId, DocumentKind kind, String xmlBody) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return IntegratorSendResult.notConfigured();
        }
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.send(ctx, kind, xmlBody);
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
                log.warn("e-Fatura/e-İrsaliye entegratörü basarisiz yanit döndü: url={} status={}", url, response.statusCode());
            }
            return new IntegratorSendResult(
                    success,
                    response.statusCode(),
                    response.body(),
                    success ? null : "Entegrator HTTP " + response.statusCode() + " döndü: " + trim(response.body()));
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("e-Fatura/e-İrsaliye entegratörüne erişilemedi: url={} hata={}", url, e.toString());
            return new IntegratorSendResult(false, null, null, "Entegratöre erişilemedi: " + detail(e));
        }
    }

    /** bkz. sınıf yorumu - GET {@code {baseUrl}{kind}/{uuid}/status}, JSON yanıtındaki {@code
     * status} alanını okur (jenerik entegratör sözleşmesi - belirli bir gerçek satıcının API'si
     * DEĞİL, {@link UblXmlBuilder}/{@link #send} ile AYNI "genel amaçlı adaptör" ilkesi). */
    public IntegratorQueryResult query(Long companyId, DocumentKind kind, String uuid) {
        IntegrationContext ctx = activeContext(companyId);
        if (ctx == null) {
            return IntegratorQueryResult.notConfigured();
        }
        if (UyumsoftEInvoiceClient.PROVIDER_CODE.equals(ctx.providerCode())) {
            return uyumsoftClient.query(ctx, uuid);
        }
        Config config = readConfig(ctx);
        if (config.baseUrl() == null || config.baseUrl().isBlank()) {
            return IntegratorQueryResult.notConfigured();
        }
        String url = joinUrl(config.baseUrl(), kind.pathSuffix) + "/" + uuid + "/status";

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(config.timeoutMs())).build();
        HttpRequest.Builder requestBuilder =
                HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofMillis(config.timeoutMs())).GET();
        authorize(requestBuilder, config);

        try {
            HttpResponse<String> response = client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("e-Fatura/e-İrsaliye Sorgula başarısız yanıt döndü: url={} status={}", url, response.statusCode());
                return new IntegratorQueryResult(
                        false, null, "Entegratör HTTP " + response.statusCode() + " döndü: " + trim(response.body()));
            }
            JsonNode node = objectMapper.readTree(response.body());
            String status = node.hasNonNull("status") ? node.get("status").asText() : null;
            if (status == null || status.isBlank()) {
                return new IntegratorQueryResult(false, null, "Entegratör yanıtında 'status' alanı yok: " + trim(response.body()));
            }
            return new IntegratorQueryResult(true, status.toUpperCase(java.util.Locale.ROOT), null);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("e-Fatura/e-İrsaliye Sorgula sırasında entegratöre erişilemedi: url={} hata={}", url, e.toString());
            return new IntegratorQueryResult(false, null, "Entegratöre erişilemedi: " + detail(e));
        }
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
