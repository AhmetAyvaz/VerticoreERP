-- bkz. kullanicinin "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ (KODA HİÇBİR ŞEY GÖMME)"
-- talimati bolum 3 - E-Mail (SMTP)/SMS parametreleri, SEC_* (V67) ile AYNI ilkeyle mevcut,
-- kanitlanmis system_parameters/Kontrol Paneli altyapisina eklenir - AYRI bir tablo
-- ACILMADI (GOREV'in "dinamik bir system_settings tablosunda sakla" istegi zaten bu tablonun
-- KENDISI). application.yml/application.properties'te HICBIR SMTP/SMS bilgisi YOKTUR -
-- EmailService/SmsService bu degerleri HER gonderimde SystemParameterService uzerinden,
-- sirket bazinda, CANLI okur.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES
    (1, 'SYSTEM', 'SMTP_HOST', 'STRING', '', 'SMTP sunucu adresi (örn. smtp.gmail.com).', true, 'SMTP Host', '', ''),
    (1, 'SYSTEM', 'SMTP_PORT', 'INTEGER', '587', 'SMTP sunucu portu (TLS için genellikle 587, SSL için 465).', true, 'SMTP Port', '', ''),
    (1, 'SYSTEM', 'SMTP_USERNAME', 'STRING', '', 'SMTP kimlik doğrulama kullanıcı adı.', true, 'SMTP Kullanıcı Adı', '', ''),
    (1, 'SYSTEM', 'SMTP_PASSWORD', 'STRING', '', 'SMTP kimlik doğrulama şifresi / uygulama şifresi.', true, 'SMTP Şifre', '', ''),
    (1, 'SYSTEM', 'SMTP_TLS_ENABLED', 'BOOLEAN', 'true', 'STARTTLS/SSL şifrelemesi kullanılsın.', true, 'TLS/SSL Aktif', '', ''),
    (1, 'SYSTEM', 'SMTP_FROM_NAME', 'STRING', 'VertiCore SERP', 'Giden e-postalarda görünecek gönderen adı.', true, 'Gönderen Adı (From Name)', '', ''),
    (1, 'SYSTEM', 'SMTP_FROM_EMAIL', 'STRING', '', 'Giden e-postalarda görünecek gönderen adresi.', true, 'Gönderen E-Posta (From Email)', '', ''),
    (1, 'SYSTEM', 'SMS_PROVIDER', 'ENUM', 'NETGSM', 'Kullanılacak SMS sağlayıcısı.', true, 'SMS Sağlayıcı', 'NETGSM,IYS,HEADER_APIVENDOR,DIGER', ''),
    (1, 'SYSTEM', 'SMS_API_KEY', 'STRING', '', 'SMS sağlayıcısının API anahtarı.', true, 'API Key', '', ''),
    (1, 'SYSTEM', 'SMS_API_SECRET', 'STRING', '', 'SMS sağlayıcısının API gizli anahtarı (bazı sağlayıcılarda gerekmeyebilir).', true, 'API Secret', '', ''),
    (1, 'SYSTEM', 'SMS_ORIGINATOR', 'STRING', '', 'SMS başlığı / gönderen adı (Originator/Header).', true, 'Başlık / Originator', '', ''),
    (1, 'SYSTEM', 'SMS_API_BASE_URL', 'STRING', '', 'SMS sağlayıcısının API taban adresi.', true, 'API Base URL', '', ''),
    -- bkz. UserService#invite/AuthController#forgotPassword - davet/şifre sıfırlama
    -- e-postalarındaki bağlantının TAM adresi (frontend'in kendi origin'i) burada, koda
    -- gömülmeden tutulur; boşsa e-posta gövdesinde yalnızca token gösterilir (link kurulamaz).
    (1, 'SYSTEM', 'APP_PUBLIC_BASE_URL', 'STRING', '', 'Sistemin dışarıdan erişilen adresi (örn. https://erp.sirketiniz.com) - davet/şifre sıfırlama e-postalarındaki bağlantılar için kullanılır.', true, 'Uygulama Genel Adresi', '', '')
ON CONFLICT DO NOTHING;
