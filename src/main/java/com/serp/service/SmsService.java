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
 * bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS Ayarları MODÜLÜ" talimatı bölüm 3 - "SMS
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
            if ("SIMULATED".equals(provider)) {
                return true; // anahtarsız deneme: mesaj gönderilmez, simulated_sms tablosuna yazılır
            }
            if ("ILETIMERKEZI".equals(provider)) {
                return apiKey != null && !apiKey.isBlank() && apiSecret != null && !apiSecret.isBlank();
            }
            return baseUrl != null && !baseUrl.isBlank();
        }
    }

    public record SendResult(boolean success, Integer httpStatus, String errorMessage) {
        public static SendResult notConfigured() {
            return new SendResult(false, null, "SMS ayarları yapılandırılmadı - Sistem > SMS Ayarları ekranından API Base URL girin.");
        }
    }

    private final SystemParameterService systemParameterService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public SmsService(SystemParameterService systemParameterService, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.systemParameterService = systemParameterService;
        this.jdbc = jdbc;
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
        if ("SIMULATED".equals(config.provider())) {
            jdbc.update("INSERT INTO simulated_sms (company_id, phone, message) VALUES (?, ?, ?)", companyId, phoneNumber, message.substring(0, Math.min(message.length(), 1000)));
            return new SendResult(true, 200, null);
        }
        if ("ILETIMERKEZI".equals(config.provider())) {
            return sendIletiMerkezi(config, phoneNumber, message);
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

    /**
     * İleti Merkezi JSON API: {@code POST /v1/send-sms/json} (kimlik: key + hash). Alıcı numarası ülke kodlu rakam dizisidir (905xxxxxxxxx). Başarı: yanıttaki
     * {@code response.status.code == 200}. Taban adres boşsa {@code https://api.iletimerkezi.com}. NOT: gerçek hesapla henüz doğrulanmadı (anahtar bekleniyor);
     * anahtar girilip SMS_PROVIDER=ILETIMERKEZI seçilince canlıya geçer. Anahtar/hash loglanmaz.
     */
    private SendResult sendIletiMerkezi(SmsConfig config, String phone, String message) {
        String base = config.baseUrl() == null || config.baseUrl().isBlank() ? "https://api.iletimerkezi.com" : config.baseUrl().replaceAll("/+$", "");
        var om = new com.fasterxml.jackson.databind.ObjectMapper();
        var root = om.createObjectNode();
        var req = root.putObject("request");
        var auth = req.putObject("authentication");
        auth.put("key", config.apiKey());
        auth.put("hash", config.apiSecret());
        var order = req.putObject("order");
        order.put("sender", config.originator());
        var msg = order.putObject("message");
        msg.put("text", message);
        msg.putObject("receipents").putArray("number").add(phone);
        try {
            HttpResponse<String> r = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build().send(HttpRequest.newBuilder().uri(URI.create(base + "/v1/send-sms/json"))
                    .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json; charset=UTF-8").POST(HttpRequest.BodyPublishers.ofString(om.writeValueAsString(root), StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int code = om.readTree(r.body()).path("response").path("status").path("code").asInt(0);
            boolean ok = r.statusCode() == 200 && code == 200;
            if (!ok) {
                log.warn("İleti Merkezi SMS reddetti: http={} kod={}", r.statusCode(), code);
            }
            return new SendResult(ok, r.statusCode(), ok ? null : "İleti Merkezi hata döndü (kod " + code + ").");
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("İleti Merkezi'ne erişilemedi: {}", e.getClass().getSimpleName());
            return new SendResult(false, null, "İleti Merkezi'ne erişilemedi.");
        }
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String detail(Exception e) {
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.getClass().getSimpleName();
    }
}
