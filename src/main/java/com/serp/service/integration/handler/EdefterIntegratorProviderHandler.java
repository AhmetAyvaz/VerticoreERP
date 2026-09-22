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
 * bkz. kullanıcı talebi ("e-imza entegrasyonunu Entegrasyonlar sayfasından yönetelim, Sistem
 * Kontrol Paneli'nde veri tekrarı olmasın") - e-Defter berat İMZALAMA + GİB'e GÖNDERİM
 * entegratörü (Uyumsoft vb. - bir entegratör firma tipik olarak ikisini de aynı hesap altında
 * sunar). {@code EDonusumIntegrationHandler} (e-Fatura) ile AYNI desen, ama BİLEREK AYRI bir
 * kategoride ({@link IntegrationCategory#EDEFTER}) - {@code EInvoiceIntegratorClient.
 * resolveActive} kategori başına TEK aktif kayıt varsayar, e-Defter'i E_TRANSFORMATION'a
 * karıştırmak e-Fatura gönderimini bozardı.
 *
 * <p><b>GERÇEK downstream:</b> {@code IntegratorSignerProvider} (imza) ve
 * {@code IntegratorSubmissionProvider} (GİB gönderimi) bu yapılandırmayı
 * {@code IntegrationConfigService.resolveActive(companyId, EDEFTER)} ile okur - artık ayrı
 * {@code system_parameters}/{@code edefter_secrets} YOK, sırlar bu ekranın kendi şifreli
 * {@code credentials_json}'ında. Bu handler'ın görevi yalnızca bağlantı testi (health-check).
 */
@Component
public class EdefterIntegratorProviderHandler implements IntegrationProviderHandler {

    public static final String CODE = "EDEFTER_INTEGRATOR";

    private static final IntegrationProviderDefinition DEF = new IntegrationProviderDefinition(
            CODE, IntegrationCategory.EDEFTER, "e-Defter Entegratörü (İmza + GİB Gönderim)",
            "e-Defter beratlarını Mali Mühür ile imzalayan ve GİB'e gönderen entegratör (Uyumsoft vb. - "
                    + "genelde e-Fatura hesabınızla AYNI sağlayıcı, ayrı bir e-Defter API'si sunar). "
                    + "İmza ve gönderim uç noktaları farklı olabileceğinden ayrı alanlar halinde tutulur.",
            List.of(
                    IntegrationFormField.url("signEndpoint", "İmza Uç Noktası", true,
                            "https://entegrator.ornek.com/edefter/sign"),
                    IntegrationFormField.secret("signingToken", "İmza API Anahtarı", true),
                    IntegrationFormField.url("submitEndpoint", "GİB Gönderim Uç Noktası", true,
                            "https://entegrator.ornek.com/edefter/submit"),
                    IntegrationFormField.secret("submissionToken", "Gönderim API Anahtarı", true),
                    IntegrationFormField.url("statusEndpoint", "Durum Sorgu Uç Noktası", false,
                            "https://entegrator.ornek.com/edefter/status"),
                    IntegrationFormField.url("timestampEndpoint", "Zaman Damgası (TSA) Uç Noktası", false,
                            "GİB erişilemediğinde yasal süre kaçmasın diye - opsiyonel"),
                    IntegrationFormField.number("timeoutMs", "Zaman Aşımı (ms)", "20000"),
                    IntegrationFormField.number("maxRetry", "Geçici Hatada Maks. Yeniden Deneme", "5")),
            true,   // supportsHealthCheck
            true);  // wired

    @Override
    public IntegrationProviderDefinition definition() {
        return DEF;
    }

    @Override
    public IntegrationResult healthCheck(IntegrationContext ctx) {
        String signEndpoint = ctx.get("signEndpoint", "");
        if (signEndpoint.isBlank()) {
            return IntegrationResult.notConfigured("İmza uç noktası girilmedi.");
        }
        int timeoutMs = ctx.getInt("timeoutMs", 20000);
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(signEndpoint))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .GET()
                    .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            if (code == 401 || code == 403) {
                return new IntegrationResult("AUTH_ERROR", code, clip(resp.body()),
                        "Kimlik doğrulama reddedildi (HTTP " + code + ") - API anahtarını kontrol edin.");
            }
            // 2xx/3xx/404/405 -> adres erişilebilir sayılır (imza uç noktası GET'e 405 dönebilir, o da erişilebilirliği kanıtlar).
            if (code < 500) {
                return new IntegrationResult("HEALTHY", code, clip(resp.body()), null);
            }
            return new IntegrationResult("UNREACHABLE", code, clip(resp.body()), "Entegratör HTTP " + code + " döndü.");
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
