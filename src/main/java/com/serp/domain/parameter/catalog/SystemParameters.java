package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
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
            .desc("Sistemin dışarıdan erişilen adresi (örn. https://erp.şirket.com) - davet/şifre sıfırlama e-postalarındaki bağlantılar için.")
            .consumedBy("web.AuthController", "service.UserService").build(),

        // bkz. "Integration Hub" - E_INTEGRATION_* parametreleri V146/V147 ile integration_configs
        // tablosuna taşındı ve system_parameters'tan kaldırıldı. Yapılandırma: Sistem > Entegrasyonlar.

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

        of("SYS_SUPPORT_ACCESS_ENABLED", SYSTEM, BOOLEAN, "true").title("Destek Erişimine İzin Ver")
            .desc("Açıksa platform destek ekibi, gerekçe göstererek ve en fazla 60 dakikalığına şirket adına oturum açabilir; her işlem denetim izine yazılır.")
            .consumedBy("web.AuthController", "security.JwtAuthenticationFilter").build(),

        of("SEC_INVITE_EXPIRY_DAYS", SYSTEM, INTEGER, "7").title("Kullanıcı Daveti Geçerlilik Süresi").unit("gün").range("1", "90")
            .desc("Kullanıcıya gönderilen davet bağlantısının geçerlilik süresi.")
            .consumedBy("service.UserService").build(),

        of("SYS_DEFAULT_VAT_RATE", SYSTEM, DECIMAL, "20").title("Varsayılan KDV Oranı").unit("%").range("0", "100")
            .desc("Ürün kartında KDV oranı tanımlı değilse irsaliyeden fatura ve gelen e-belge içe aktarmada kullanılan oran.")
            .consumedBy("service.DeliveryNoteToInvoiceService", "service.einvoice.inbound.InboundEDocumentService").build(),

        of("SYS_UPLOAD_MAX_MB", SYSTEM, INTEGER, "10").title("Dosya Yükleme Üst Sınırı").unit("MB").range("1", "100")
            .desc("Personel belgesi ve sipariş eki gibi yüklemelerde izin verilen en büyük dosya boyutu.")
            .consumedBy("service.EmployeeDocumentService", "web.PurchaseOrderAttachmentController").build(),

        of("SYS_UPLOAD_ALLOWED_EXTENSIONS", SYSTEM, STRING, "pdf,png,jpg,jpeg,gif,txt,csv,doc,docx,xls,xlsx,odt,ods").title("İzinli Dosya Uzantıları")
            .desc("Yüklemede kabul edilen uzantılar (virgülle). Çalıştırılabilir/aktif içerik uzantıları (exe, html, svg, js, php…) buraya yazılsa da HER ZAMAN reddedilir.")
            .consumedBy("service.EmployeeDocumentService", "web.PurchaseOrderAttachmentController").build(),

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
        of("SMTP_FROM_NAME", SYSTEM, STRING, "VertiCore SERP").title("Gönderen Adı (From Name)").desc("Giden e-postalarda görünecek gönderen adı.")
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
