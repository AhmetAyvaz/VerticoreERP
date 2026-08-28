package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.EmailService;
import com.serp.service.PermissionService;
import com.serp.service.SmsService;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ" talimatı bölüm 3 -
 * "Bağlantıyı Test Et / Test E-postası Gönder" / "Test SMS'i Gönder" butonları. Ayarların
 * KENDİSİ (host/port/api key vb.) ayrı bir CRUD uç noktası GEREKTİRMEZ - mevcut, genel amaçlı
 * `GET/PUT /api/settings/parameters` (module=SYSTEM) altyapısı zaten SEC_* ve E_INTEGRATION_*
 * ile AYNI şekilde SMTP_* ve SMS_* parametrelerini de listeler/günceller (bkz.
 * SecuritySettingsPage.tsx'teki AYNI desen). Bu controller SADECE "test gönder" eylemlerini
 * taşır.
 */
@RestController
public class EmailSmsSettingsController {

    private final EmailService emailService;
    private final SmsService smsService;
    private final PermissionService permissionService;

    public EmailSmsSettingsController(EmailService emailService, SmsService smsService, PermissionService permissionService) {
        this.emailService = emailService;
        this.smsService = smsService;
        this.permissionService = permissionService;
    }

    @PostMapping("/api/system/email-settings/test")
    public Map<String, Object> testEmail(@RequestBody Map<String, String> body) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        String toEmail = body.get("toEmail");
        if (toEmail == null || toEmail.isBlank()) {
            throw new IllegalArgumentException("Test e-postasının gönderileceği adres zorunludur");
        }
        var result = emailService.send(
                CurrentUser.get().companyId(),
                toEmail,
                "VertiCore SERP - Test E-postası",
                "<p>Bu, SMTP ayarlarınızın doğru çalıştığını doğrulamak için gönderilen bir test e-postasıdır.</p>"
                        + "<p>Bu e-postayı aldıysanız SMTP yapılandırmanız başarıyla çalışıyor demektir.</p>");
        if (!result.success()) {
            throw new com.serp.service.BusinessRuleViolationException(result.errorMessage());
        }
        return Map.of("success", true);
    }

    @PostMapping("/api/system/sms-settings/test")
    public Map<String, Object> testSms(@RequestBody Map<String, String> body) {
        permissionService.requireAdminOrManager(CurrentUser.get().role());
        String toPhone = body.get("toPhone");
        if (toPhone == null || toPhone.isBlank()) {
            throw new IllegalArgumentException("Test SMS'inin gönderileceği telefon numarası zorunludur");
        }
        var result = smsService.send(CurrentUser.get().companyId(), toPhone, "VertiCore SERP: SMS ayarlarınız başarıyla çalışıyor. Bu bir test mesajıdır.");
        if (!result.success()) {
            throw new com.serp.service.BusinessRuleViolationException(result.errorMessage());
        }
        return Map.of("success", true);
    }
}
