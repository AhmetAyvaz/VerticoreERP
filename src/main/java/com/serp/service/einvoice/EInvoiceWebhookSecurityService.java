package com.serp.service.einvoice;

import com.serp.domain.integration.IntegrationCategory;
import com.serp.security.WebhookAuthException;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

/**
 * bkz. kullanıcının E-Dönüşüm master promptu bölüm 4 - "Header üzerindeki X-Signature veya
 * Bearer token kontrolünü E_INTEGRATION_WEBHOOK_SECRET ile doğrula. Doğrulanmayan istekleri
 * HTTP 401 ile reddet." {@code X-Signature}: ÖNCE HMAC-SHA256(ham gövde, gizli anahtar) hex
 * olarak denenir (gerçek entegratörlerin yaygın kullandığı standart imza yöntemi); eşleşmezse
 * gizli anahtarın DOĞRUDAN KENDİSİ olarak da denenir (bkz. gerçek dünyada bulunan bir örnek -
 * kullanıcının kendi test entegratör panelinin `X-Signature` başlığına HMAC hesaplamadan ham
 * paylaşılan anahtarı koyması - daha az sofistike entegratörlerde YAYGIN bir kalıp). {@code
 * Authorization: Bearer}: gizli anahtarın doğrudan kendisi. Üçü de sabit-zamanlı ({@link
 * MessageDigest#isEqual}) karşılaştırılır (zamanlama saldırısı önlemi) - hangi yol kullanılırsa
 * kullanılsın, doğrulama HER ZAMAN AYNI yapılandırılmış gizli anahtara karşı yapılır.
 */
@Service
public class EInvoiceWebhookSecurityService {

    private final IntegrationConfigService integrationConfigService;

    public EInvoiceWebhookSecurityService(IntegrationConfigService integrationConfigService) {
        this.integrationConfigService = integrationConfigService;
    }

    public void verify(Long companyId, String rawBody, String signatureHeader, String authorizationHeader) {
        // bkz. "Integration Hub" - webhook sırrı artık integration_configs (E_TRANSFORMATION, aktif)
        // credentials'ından okunur (at-rest AES-GCM şifreli).
        String secret = integrationConfigService.resolveActive(companyId, IntegrationCategory.E_TRANSFORMATION)
                .map(ctx -> ctx.get("webhookSecret", ""))
                .orElse("");
        if (secret == null || secret.isBlank()) {
            // Gizli anahtar tanımlı değilse TÜM webhook istekleri güvenli varsayılan olarak reddedilir.
            throw new WebhookAuthException("Webhook doğrulaması yapılandırılmamış (Sistem > Entegrasyonlar → e-Dönüşüm → Webhook Gizli Anahtarı boş).");
        }
        if (signatureHeader != null && !signatureHeader.isBlank()) {
            String trimmed = signatureHeader.trim();
            String expectedHmac = hmacSha256Hex(rawBody, secret);
            if (constantTimeEquals(expectedHmac, trimmed) || constantTimeEquals(secret, trimmed)) {
                return;
            }
            throw new WebhookAuthException("Geçersiz X-Signature.");
        }
        if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
            String token = authorizationHeader.substring("Bearer ".length()).trim();
            if (constantTimeEquals(secret, token)) {
                return;
            }
            throw new WebhookAuthException("Geçersiz Authorization token.");
        }
        throw new WebhookAuthException("X-Signature veya Authorization: Bearer başlığı zorunludur.");
    }

    private static String hmacSha256Hex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(raw.length * 2);
            for (byte b : raw) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HMAC hesaplanamadı", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
