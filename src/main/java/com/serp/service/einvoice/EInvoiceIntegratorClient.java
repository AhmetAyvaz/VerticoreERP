package com.serp.service.einvoice;

import com.serp.service.SystemParameterService;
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
 * bkz. kullanicinin "Bu XML verisi... E_INTEGRATOR_BASE_URL adresine POST/SOAP isteği olarak
 * gönderilsin" talimati. Taban adres/API anahtari/zaman asimi {@code EINV_INTEGRATOR_*}
 * system_parameters'indan (V65) sirket bazinda okunur - JDK'nin kendi {@link HttpClient}'i
 * kullanilir (yeni bir kutuphane bagimliligi EKLENMEDI). RabbitMqEventPublisher ile AYNI
 * "best-effort, hatayi yut/logla, is islemini asla ACID-kirici sekilde bozma" ilkesi burada da
 * gecerli - fark su ki burada sonuc (basarili/basarisiz) CAGIRANA donuk bir sekilde raporlanir
 * (bkz. IntegratorSendResult), cunku faturanin/irsaliyenin durumu bu sonuca gore guncellenir.
 *
 * <p>{@code EINV_INTEGRATOR_BASE_URL} bos ise (varsayilan, gercek bir entegrator abonesi
 * girilmediyse) hicbir aga cikilmaz - dogrudan "yapilandirilmadi" basarisizligi doner. Bu,
 * eski davranistaki SESSIZ simulasyona (her zaman basarili varsayma) BILINCLI olarak
 * DONULMEDIGI anlamina gelir - kullanici gercek bir entegrasyon istedi, gercek olmayani
 * basariliymis gibi gostermek yaniltici olurdu.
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

    public record IntegratorSendResult(boolean success, Integer httpStatus, String responseBody, String errorMessage) {
        public static IntegratorSendResult notConfigured() {
            return new IntegratorSendResult(
                    false, null, null,
                    "EINV_INTEGRATOR_BASE_URL parametresi tanimli degil - Kontrol Paneli > e-Fatura sekmesinden gercek entegrator adresi girilmeden gonderim yapilamaz.");
        }
    }

    private final SystemParameterService systemParameterService;

    public EInvoiceIntegratorClient(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    public IntegratorSendResult send(Long companyId, DocumentKind kind, String xmlBody) {
        String baseUrl = systemParameterService.getString(companyId, "EINV_INTEGRATOR_BASE_URL", "");
        if (baseUrl == null || baseUrl.isBlank()) {
            return IntegratorSendResult.notConfigured();
        }
        String apiKey = systemParameterService.getString(companyId, "EINV_INTEGRATOR_API_KEY", "");
        int timeoutMs = systemParameterService.getInteger(companyId, "EINV_INTEGRATOR_TIMEOUT_MS", 15000);

        String url = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        url = url + kind.pathSuffix;

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(timeoutMs)).build();
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/xml; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(xmlBody, java.nio.charset.StandardCharsets.UTF_8));
        if (apiKey != null && !apiKey.isBlank()) {
            requestBuilder.header("Authorization", "Bearer " + apiKey);
        }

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
            String detail = e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
            return new IntegratorSendResult(false, null, null, "Entegratöre erişilemedi: " + detail);
        }
    }

    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 500 ? s.substring(0, 500) + "…" : s;
    }
}
