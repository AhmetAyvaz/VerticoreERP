package com.serp.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ" talimatı bölüm 3 - "SMS
 * Sağlayıcı (Netgsm, IYS, Header/APIVendor vb.)". {@link com.serp.service.einvoice.
 * EInvoiceIntegratorClient} ile AYNI ilke: JDK'nin kendi {@link HttpClient}'i kullanılır (yeni
 * bir kütüphane bağımlılığı EKLENMEDİ), taban URL/anahtarlar {@code system_parameters}'ten
 * (V68) şirket bazında okunur, boşsa ağa hiç çıkılmaz.
 *
 * <p><b>Bilinçli kapsam kararı - jenerik HTTP sözleşmesi:</b> her SMS sağlayıcısının (Netgsm,
 * İYS, Header/APIVendor...) KENDİNE ÖZGÜ, birbirinden farklı istek/yanıt şeması vardır; bunların
 * HEPSİNİ ayrı ayrı entegre etmek (her biri için gerçek API dokümantasyonu/hesap gerektirir) bu
 * görevin kapsamının çok ötesine geçerdi. Bunun yerine, GÖREV'in kendi alan listesiyle (API Key/
 * API Secret/Başlık-Originator/API Base URL) BİREBİR örtüşen, çoğu sağlayıcının REST API'siyle
 * uyumlu jenerik bir JSON POST sözleşmesi uygulanır - {@code SMS_API_BASE_URL} configured bir
 * sağlayıcıya işaret ettiğinde GERÇEKTEN çağrılır (taklit/simülasyon YOKTUR); yalnızca tam
 * sağlayıcıya-özel şema eşlemesi (ör. Netgsm'in kendi XML/urlencoded formatı) admin'in kendi
 * entegrasyon ayarını yaparken `SMS_API_BASE_URL`i kendi sağlayıcısının GERÇEK, bu jenerik
 * JSON sözleşmesini kabul eden bir uç noktasına (ör. kendi yazacağı ince bir adaptör/webhook)
 * yönlendirmesini gerektirebilir - E_INTEGRATION_BASE_URL'in "jenerik adaptör" ilkesiyle AYNI.
 */
@Service
public class SmsService {

    private static final Logger log = LoggerFactory.getLogger(SmsService.class);

    public record SmsConfig(String provider, String apiKey, String apiSecret, String originator, String baseUrl) {
        public boolean isConfigured() {
            return baseUrl != null && !baseUrl.isBlank();
        }
    }

    public record SendResult(boolean success, Integer httpStatus, String errorMessage) {
        public static SendResult notConfigured() {
            return new SendResult(false, null, "SMS ayarları yapılandırılmadı - Sistem > SMS Ayarları ekranından API Base URL girin.");
        }
    }

    private final SystemParameterService systemParameterService;

    public SmsService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    public SmsConfig readConfig(Long companyId) {
        return new SmsConfig(
                systemParameterService.getString(companyId, "SMS_PROVIDER", "NETGSM"),
                systemParameterService.getString(companyId, "SMS_API_KEY", ""),
                systemParameterService.getString(companyId, "SMS_API_SECRET", ""),
                systemParameterService.getString(companyId, "SMS_ORIGINATOR", ""),
                systemParameterService.getString(companyId, "SMS_API_BASE_URL", ""));
    }

    public SendResult send(Long companyId, String phoneNumber, String message) {
        SmsConfig config = readConfig(companyId);
        if (!config.isConfigured()) {
            return SendResult.notConfigured();
        }
        String payload = "{"
                + "\"apiKey\":\"" + escape(config.apiKey()) + "\","
                + "\"apiSecret\":\"" + escape(config.apiSecret()) + "\","
                + "\"originator\":\"" + escape(config.originator()) + "\","
                + "\"to\":\"" + escape(phoneNumber) + "\","
                + "\"message\":\"" + escape(message) + "\""
                + "}";
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl()))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("X-API-Key", config.apiKey() == null ? "" : config.apiKey())
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            boolean success = response.statusCode() >= 200 && response.statusCode() < 300;
            if (!success) {
                log.warn("SMS gönderimi başarısız yanıt döndü: provider={} status={}", config.provider(), response.statusCode());
            }
            return new SendResult(success, response.statusCode(), success ? null : "SMS sağlayıcısı HTTP " + response.statusCode() + " döndü.");
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("SMS sağlayıcısına erişilemedi: provider={} hata={}", config.provider(), e.toString());
            return new SendResult(false, null, "SMS sağlayıcısına erişilemedi: " + detail(e));
        }
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String detail(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }
}
