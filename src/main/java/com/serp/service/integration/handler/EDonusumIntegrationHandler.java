package com.serp.service.integration.handler;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationFormField;
import com.serp.service.integration.IntegrationProviderDefinition;
import com.serp.service.integration.IntegrationProviderHandler;
import com.serp.service.integration.IntegrationResult;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" talimatı - e-Fatura / e-İrsaliye entegratörü. GERÇEK downstream:
 * {@code EInvoiceIntegratorClient} (Satış/Alış Faturası + e-İrsaliye "GİB'e Gönder / Sorgula")
 * ve {@code EInvoiceWebhookSecurityService} bu yapılandırmayı okur. Bu handler'ın görevi
 * bağlantı testi (health-check); belge gönderimi ilgili fatura ekranlarından yapılır.
 */
@Component
public class EDonusumIntegrationHandler implements IntegrationProviderHandler {

    public static final String CODE = "GENERIC";

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(
            CODE, IntegrationCategory.E_TRANSFORMATION, "e-Dönüşüm Entegratörü (Genel)",
            "UBL-TR 2.1 XML'i HTTP POST ile ileten jenerik e-Fatura/e-İrsaliye entegratörü. "
                    + "Uyumsoft/Logo/Sovos gibi belirli sağlayıcı adaptörleri sonraki fazlarda eklenecektir.",
            List.of(
                    IntegrationFormField.url("baseUrl", "Entegratör Adresi", true, "https://entegrator.ornek.com/api/v1"),
                    IntegrationFormField.secret("apiKey", "API Anahtarı (Bearer)", false),
                    IntegrationFormField.secret("webhookSecret", "Webhook Gizli Anahtarı (HMAC / Bearer)", false),
                    IntegrationFormField.number("timeoutMs", "Zaman Aşımı (ms)", "15000")),
            true,   // supportsHealthCheck
            true);  // wired

    @Override
    public IntegrationProviderDefinition definition() {
        return DEF;
    }

    @Override
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        String baseUrl = ctx.get("baseUrl", "");
        if (baseUrl.isBlank()) {
            return IntegrationResult.notConfigured("Entegratör adresi girilmedi.");
        }
        int timeoutMs = ctx.getInt("timeoutMs", 15000);
        String apiKey = ctx.get("apiKey", "");
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET();
            if (!apiKey.isBlank()) {
                rb.header("Authorization", "Bearer " + apiKey);
            }
            if (ctx.testMode()) {
                rb.header("X-Integrator-Test-Mode", "true");
            }
            HttpResponse<String> resp = client.send(rb.build(), HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            if (code == 401 || code == 403) {
                return new IntegrationResult("AUTH_ERROR", code, clip(resp.body()),
                        "Kimlik doğrulama reddedildi (HTTP " + code + ") - API anahtarını kontrol edin.");
            }
            // 2xx/3xx/404/405 → adres erişilebilir sayılır (kök path 404 dönebilir)
            if (code < 500) {
                return new IntegrationResult("HEALTHY", code, clip(resp.body()), null);
            }
            return new IntegrationResult("UNREACHABLE", code, clip(resp.body()),
                    "Entegratör HTTP " + code + " döndü.");
        } catch (java.net.http.HttpTimeoutException e) {
            return IntegrationResult.timeout("Bağlantı zaman aşımına uğradı (" + timeoutMs + " ms).");
        } catch (Exception e) {
            return IntegrationResult.unreachable("Entegratöre erişilemedi: "
                    + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        }
    }

    private static String clip(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > 500 ? s.substring(0, 500) + "…" : s;
    }
}
