package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.SYSTEM;

import java.util.List;

/** bkz. test.md FP-01 - SYSTEM modülü parametre kataloğu (güvenlik + entegrasyon + altyapı). */
final class SystemParameters {

    private SystemParameters() {}

    static final List<ParameterDefinition> LIST = List.of(
        of("APP_PUBLIC_BASE_URL", SYSTEM, STRING, "").title("Uygulama Genel Adresi")
            .desc("Sistemin dışarıdan erişilen adresi (örn. https://erp.sirket.com) - davet/şifre sıfırlama e-postalarındaki bağlantılar için.")
            .consumedBy("web.AuthController", "service.UserService").build(),

        of("EFATURA_PROVIDER", SYSTEM, ENUM, "NONE").enumOpts("NONE,FORIBA,UYUMSOFT,LOGO,QNB_EFINANS")
            .title("e-Fatura Sağlayıcısı")
            .desc("Legacy anahtar - e-Fatura entegratörü artık E_INTEGRATION_* ile yapılandırılır. (Hiçbir kod okumaz.)")
            .consumedBy().build(),

        of("E_INTEGRATION_API_KEY", SYSTEM, STRING, "").title("e-Dönüşüm API Anahtarı").secret()
            .desc("Entegratör servisine gönderilen isteklerin Authorization: Bearer başlığına eklenecek API anahtarı.")
            .consumedBy("service.einvoice.EInvoiceIntegratorClient").build(),

        of("E_INTEGRATION_BASE_URL", SYSTEM, STRING, "http://localhost:8088/api/v1/mock/integrator")
            .title("e-Dönüşüm Entegratör Adresi")
            .desc("e-Fatura/e-İrsaliye entegratör servisinin taban adresi. Boş bırakılırsa hiçbir dış çağrı yapılmaz.")
            .consumedBy("service.einvoice.EInvoiceIntegratorClient").build(),

        of("E_INTEGRATION_IS_TEST_MODE", SYSTEM, BOOLEAN, "true").title("Test Modu")
            .desc("Açıkken entegratöre 'X-Integrator-Test-Mode: true' başlığı gönderilir (belge test kuyruğuna alınır, GİB'e canlı gönderilmez) ve UI'de 'TEST MODU' rozeti gösterilir.")
            .consumedBy("service.einvoice.EInvoiceIntegratorClient", "web (frontend - TEST MODU rozeti)").build(),

        of("E_INTEGRATION_TIMEOUT_MS", SYSTEM, INTEGER, "15000").title("e-Dönüşüm Zaman Aşımı").unit("ms").min("1000").advanced()
            .desc("Entegratör HTTP çağrısı için bağlantı/yanıt zaman aşımı (ms).")
            .consumedBy("service.einvoice.EInvoiceIntegratorClient").build(),

        of("E_INTEGRATION_WEBHOOK_SECRET", SYSTEM, STRING, "").title("e-Dönüşüm Webhook Gizli Anahtarı").secret()
            .desc("Entegratörden gelen webhook isteklerinin X-Signature (HMAC-SHA256) / Bearer başlığını doğrulamak için paylaşılan sır. Boşsa TÜM webhook istekleri 401.")
            .consumedBy("service.einvoice.EInvoiceWebhookSecurityService").build(),

        of("SEC_CONCURRENT_SESSION_LIMIT", SYSTEM, INTEGER, "0").title("Eşzamanlı Oturum Sınırı").unit("oturum").range("0", "50")
            .desc("Bir kullanıcının aynı anda açık tutabileceği maksimum oturum/cihaz sayısı (0 = sınırsız).")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SEC_LOCKOUT_MINUTES", SYSTEM, INTEGER, "15").title("Hesap Kilitleme Süresi").unit("dakika").range("1", "1440")
            .desc("Hesap kilitlendiğinde bu süre boyunca giriş engellenir.")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SEC_MAX_LOGIN_ATTEMPTS", SYSTEM, INTEGER, "5").title("Maksimum Hatalı Deneme").unit("deneme").range("1", "20")
            .desc("Bu sayıda ardışık hatalı denemeden sonra hesap geçici kilitlenir.")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SEC_MIN_PASSWORD_LENGTH", SYSTEM, INTEGER, "8").title("Minimum Şifre Uzunluğu").unit("karakter").range("6", "64")
            .desc("Şifrelerde zorunlu minimum karakter uzunluğu.")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SEC_PASSWORD_EXPIRY_DAYS", SYSTEM, INTEGER, "90").title("Şifre Yenileme Periyodu").unit("gün").range("0", "3650")
            .desc("Bu süre dolunca kullanıcıdan ilk girişte şifre yenilemesi istenir (0 = kapalı).")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SEC_REQUIRE_DIGIT", SYSTEM, BOOLEAN, "true").title("Rakam Zorunlu").desc("Şifrede en az bir rakam zorunlu olsun.")
            .consumedBy("service.PasswordPolicyService").build(),
        of("SEC_REQUIRE_LOWERCASE", SYSTEM, BOOLEAN, "true").title("Küçük Harf Zorunlu").desc("Şifrede en az bir küçük harf zorunlu olsun.")
            .consumedBy("service.PasswordPolicyService").build(),
        of("SEC_REQUIRE_SPECIAL_CHAR", SYSTEM, BOOLEAN, "false").title("Özel Karakter Zorunlu").desc("Şifrede en az bir özel karakter zorunlu olsun.")
            .consumedBy("service.PasswordPolicyService").build(),
        of("SEC_REQUIRE_UPPERCASE", SYSTEM, BOOLEAN, "true").title("Büyük Harf Zorunlu").desc("Şifrede en az bir büyük harf zorunlu olsun.")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SEC_SESSION_TIMEOUT_MINUTES", SYSTEM, INTEGER, "30").title("Oturum Zaman Aşımı (Inactivity)").unit("dakika").range("1", "1440")
            .desc("Bu süre işlem yapılmazsa oturum sonlandırılır (frontend inaktivite takibi - madde 135).")
            .consumedBy("web.auth.AuthContext (frontend - bosta-kalma oturum zaman asimi)").build(),

        of("SEC_TOTP_ENABLED", SYSTEM, BOOLEAN, "true").title("2FA (TOTP) Özelliği Açık")
            .desc("Kapatılırsa kullanıcılar 2FA (Authenticator App) kuramaz/zorunlu tutulamaz.")
            .consumedBy("service.PasswordPolicyService").build(),

        of("SMS_API_BASE_URL", SYSTEM, STRING, "").title("SMS API Base URL").advanced().desc("SMS sağlayıcısının API taban adresi.")
            .consumedBy("service.SmsService").build(),
        of("SMS_API_KEY", SYSTEM, STRING, "").title("SMS API Key").secret().desc("SMS sağlayıcısının API anahtarı.")
            .consumedBy("service.SmsService").build(),
        of("SMS_API_SECRET", SYSTEM, STRING, "").title("SMS API Secret").secret().desc("SMS sağlayıcısının API gizli anahtarı.")
            .consumedBy("service.SmsService").build(),
        of("SMS_ORIGINATOR", SYSTEM, STRING, "").title("SMS Başlık / Originator").desc("SMS başlığı / gönderen adı.")
            .consumedBy("service.SmsService").build(),
        of("SMS_PROVIDER", SYSTEM, ENUM, "NETGSM").enumOpts("NETGSM,IYS,HEADER_APIVENDOR,DIGER").title("SMS Sağlayıcı")
            .desc("Kullanılacak SMS sağlayıcısı.").consumedBy("service.SmsService").build(),

        of("SMTP_FROM_EMAIL", SYSTEM, STRING, "").title("Gönderen E-Posta (From Email)").desc("Giden e-postalarda görünecek gönderen adresi.")
            .consumedBy("service.EmailService").build(),
        of("SMTP_FROM_NAME", SYSTEM, STRING, "VertiCore").title("Gönderen Adı (From Name)").desc("Giden e-postalarda görünecek gönderen adı.")
            .consumedBy("service.EmailService").build(),
        of("SMTP_HOST", SYSTEM, STRING, "").title("SMTP Host").desc("SMTP sunucu adresi (örn. smtp.gmail.com).")
            .consumedBy("service.EmailService").build(),
        of("SMTP_PASSWORD", SYSTEM, STRING, "").title("SMTP Şifre").secret().desc("SMTP kimlik doğrulama şifresi / uygulama şifresi.")
            .consumedBy("service.EmailService").build(),
        of("SMTP_PORT", SYSTEM, INTEGER, "587").title("SMTP Port").range("1", "65535").desc("SMTP sunucu portu (TLS için genellikle 587, SSL için 465).")
            .consumedBy("service.EmailService").build(),
        of("SMTP_TLS_ENABLED", SYSTEM, BOOLEAN, "true").title("TLS/SSL Aktif").desc("STARTTLS/SSL şifrelemesi kullanılsın.")
            .consumedBy("service.EmailService").build(),
        of("SMTP_USERNAME", SYSTEM, STRING, "").title("SMTP Kullanıcı Adı").desc("SMTP kimlik doğrulama kullanıcı adı.")
            .consumedBy("service.EmailService").build(),

        of("SYS_COMPANY_MODE", SYSTEM, ENUM, "SINGLE").enumOpts("SINGLE,MULTI_SHARED_DB,MULTI_SAAS").title("Şirket Modu")
            .desc("Sistemin tek/çoklu şirket modu. (Henüz iş mantığına bağlı değil - her zaman SINGLE.)")
            .consumedBy().build(),
        of("SYS_DEFAULT_CURRENCY", SYSTEM, STRING, "TRY").title("Varsayılan Para Birimi").regex("^[A-Z]{3}$")
            .desc("Yeni kayıtlarda varsayılan para birimi. (Henüz iş mantığına bağlı değil - kod 'TRY' sabiti kullanır.)")
            .consumedBy().build(),
        of("SYS_DELETE_POLICY", SYSTEM, ENUM, "SOFT_DELETE").enumOpts("SOFT_DELETE,HARD_DELETE").title("Silme Politikası")
            .desc("Kayıtlar kalıcı mı silinsin, pasif mi işaretlensin? (Henüz iş mantığına bağlı değil - her zaman soft-delete.)")
            .consumedBy().build(),

        of("SYS_GRAPHQL_ENABLED", SYSTEM, BOOLEAN, "true").title("GraphQL Uç Noktası Aktif mi?").advanced()
            .desc("/graphql uç noktası kullanıma açık olsun mu?").consumedBy("web.graphql.GraphQlEnabledInterceptor").build(),
        of("SYS_MESSAGE_QUEUE_PROVIDER", SYSTEM, ENUM, "RABBITMQ").enumOpts("RABBITMQ,KAFKA").title("Mesaj Kuyruğu Sağlayıcısı").advanced()
            .desc("Arka plan olay/mesaj işlemleri için kullanılacak kuyruk altyapısı.").consumedBy("events.queue.RabbitMqEventPublisher").build(),
        of("SYS_WEBHOOK_ENABLED", SYSTEM, BOOLEAN, "true").title("Webhook Motoru Aktif mi?").advanced()
            .desc("Dış sistemlere olay bildirimi gönderen webhook altyapısı çalışsın mı?").consumedBy("events.webhook.WebhookEventPublisher").build(),

        of("WARN_AND_ALLOW_CHANNEL", SYSTEM, ENUM, "AUDIT_LOG").enumOpts("AUDIT_LOG,NONE").title("Uyarı Kanalı (WARN_AND_ALLOW)")
            .desc("WARN_AND_ALLOW politikalarında işlem engellenmez ama uyarı bırakılır: AUDIT_LOG = denetim günlüğü · NONE = sessiz.")
            .consumedBy("service.WarnAndAllowChannelService").build()
    );
}
