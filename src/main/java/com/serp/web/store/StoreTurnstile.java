package com.serp.web.store;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §8 - Faz S / S11. Cloudflare Turnstile bot koruması (kayıt, giriş, şifre sıfırlama). Gizli anahtar platform ortamında ({@code SERP_STOREFRONT_TURNSTILE_SECRET})
 * tutulur, koda/veritabanına yazılmaz; boşsa koruma KAPALIdır (geliştirme/test). Açıkken doğrulama başarısızlığı ya da Cloudflare'e ulaşılamaması isteği REDDEDER (fail-closed).
 * Doğrulama adresi sabittir (kullanıcı girdisiyle belirlenmez: SSRF yok). Jeton {@code X-Captcha-Token} başlığıyla gelir (Next geçidi formdan taşır).
 */
@Component
public class StoreTurnstile {

    static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";
    private static final Logger log = LoggerFactory.getLogger(StoreTurnstile.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String secret;
    private final String siteKey;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public StoreTurnstile(@Value("${serp.storefront.turnstile-secret:}") String secret, @Value("${serp.storefront.turnstile-site-key:}") String siteKey) {
        this.secret = secret;
        this.siteKey = siteKey;
    }

    public boolean enabled() {
        return !secret.isBlank();
    }

    /** Vitrin yapılandırmasıyla istemciye verilen herkese açık site anahtarı; koruma kapalıysa boş. */
    public String siteKey() {
        return enabled() ? siteKey : "";
    }

    public void require(HttpServletRequest req, String clientIp) {
        if (!enabled()) {
            return;
        }
        String token = req.getHeader("X-Captcha-Token");
        if (token == null || token.isBlank() || token.length() > 2048) {
            throw new StoreException(HttpStatus.BAD_REQUEST, "CAPTCHA_REQUIRED", "Güvenlik doğrulamasını tamamlayın.");
        }
        try {
            String body = "secret=" + enc(secret) + "&response=" + enc(token) + (clientIp == null || clientIp.isBlank() ? "" : "&remoteip=" + enc(clientIp));
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(VERIFY_URL)).timeout(Duration.ofSeconds(5)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode n = JSON.readTree(r.body());
            if (r.statusCode() == 200 && n.path("success").asBoolean(false)) {
                return;
            }
        } catch (Exception e) {
            log.warn("Turnstile doğrulaması yapılamadı: {}", e.getClass().getSimpleName());
        }
        throw new StoreException(HttpStatus.BAD_REQUEST, "CAPTCHA_FAILED", "Güvenlik doğrulaması başarısız; tekrar deneyin.");
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
