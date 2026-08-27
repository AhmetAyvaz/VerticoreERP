-- bkz. kullanicinin "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ
-- SYSTEM REFACTORING" talimati bolum 9 - Kullanici Yonetimi ve Yetkilendirme mimarisi.
--
-- BILINCLI MIMARI KARARI: mevcut UserRole enum'u (ADMIN/MANAGER/MUHASEBECI/...) + onun
-- role_module_permissions (VIEW/EDIT/APPROVE, ErpModule bazli) tabanli kaba yetkilendirme
-- sistemi (bkz. PermissionService/RbacGuardInterceptor - TUM /api/** ucu bunu kullanir)
-- DEGISTIRILMEDI/SOKULMEDI - bu, tum backend'in mevcut, kanitlanmis guvenlik katmanidir ve
-- yerini SOKMEK genis bir regresyon riski tasirdi. Bunun YERINE, GOREV'in istedigi
-- GERCEKTEN dinamik, 4 seviyeli (Modul->Sayfa->Sekme->Buton) rol/izin agaci PARALEL, YENI
-- bir katman olarak eklenir - /users, /roles ekranlarini besler, `hasPermission('BTN_KEY')`
-- ile yeni sayfalarda kullanilir; eski RBAC sistemiyle CAKISMAZ, onu DEGISTIRMEZ.

-- =====================================================================================
-- 1. users tablosu genisletmeleri (profil, davet/sifirlama, kilitleme, 2FA, oturum meta).
-- =====================================================================================
ALTER TABLE users ADD COLUMN IF NOT EXISTS phone VARCHAR(30);
ALTER TABLE users ADD COLUMN IF NOT EXISTS title VARCHAR(100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS department VARCHAR(100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS avatar_data_url TEXT;
-- ACTIVE, INACTIVE, INVITED, LOCKED
ALTER TABLE users ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE users ADD COLUMN IF NOT EXISTS invite_token VARCHAR(100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS invite_token_expires_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS reset_token VARCHAR(100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS reset_token_expires_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN IF NOT EXISTS locked_until TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_login_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_login_ip VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS password_changed_at TIMESTAMP;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_secret VARCHAR(64);
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_enabled BOOLEAN NOT NULL DEFAULT FALSE;
-- JSON dizi olarak BCrypt-hash'lenmis tek-kullanimlik kurtarma kodlari.
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_backup_codes TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_invite_token ON users (invite_token) WHERE invite_token IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_reset_token ON users (reset_token) WHERE reset_token IS NOT NULL;

-- Mevcut satirlarin status'u is_active'e gore tutarli baslasin.
UPDATE users SET status = CASE WHEN is_active THEN 'ACTIVE' ELSE 'INACTIVE' END WHERE status = 'ACTIVE';

-- =====================================================================================
-- 2. roles - dinamik, sirket bazli rol tanimlari (bkz. GOREV bolum 9.B). Mevcut 7
-- UserRole enum degeri "sistem rolu" (is_system=true, silinemez) olarak tohumlanir ki
-- eski/yeni sistem arasinda kullanicinin gorecegi rol adlari TUTARLI kalsin.
-- =====================================================================================
CREATE TABLE IF NOT EXISTS roles (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (company_id, code)
);

INSERT INTO roles (company_id, code, name, description, is_system)
VALUES
    (1, 'ADMIN', 'Yönetici', 'Sistemin tüm modüllerine tam erişim.', true),
    (1, 'MANAGER', 'Müdür', 'Çoğu modülde geniş erişim; kurulum ekranlarına Admin ile birlikte erişebilir.', true),
    (1, 'MUHASEBECI', 'Muhasebeci', 'Muhasebe ve finans modüllerine odaklı rol.', true),
    (1, 'SATIS_PERSONELI', 'Satış Personeli', 'Satış işlemlerine odaklı rol.', true),
    (1, 'DEPO_SORUMLUSU', 'Depo Sorumlusu', 'Stok ve depo işlemlerine odaklı rol.', true),
    (1, 'KASIYER', 'Kasiyer', 'POS ve kasa işlemlerine odaklı rol.', true),
    (1, 'SOFOR_SAHA_SATIS', 'Şoför / Saha Satış', 'Saha satış ve sevkiyat işlemlerine odaklı rol.', true)
ON CONFLICT (company_id, code) DO NOTHING;

-- =====================================================================================
-- 3. permissions - hiyerarsik izin agaci (bkz. GOREV bolum 9.B "4 hiyerarsik seviye").
-- `level`: MODULE | PAGE | TAB | BUTTON. `key` sirket-bagimsiz, sabit bir kod (frontend
-- `hasPermission('KEY')` ile bunu okur). Tam uygulamadaki HER buton icin tam kapsamli
-- bir agac (yuzlerce satir) BILINCLI OLARAK kurulmadi - bunun yerine gercek modul/sayfa
-- iskeleti (MenuService.java'daki mevcut rota listesiyle TUTARLI) + bu GOREV'in kendi
-- verdigi ornek buton-seviyesi izinler (Fatura Sil/GIB'e Gonder/Excel Export vb.) tohumlanir;
-- admin Rol Yonetimi ekranindan CANLI yeni izin dugumu ekleyebilir (bkz. RoleController).
-- =====================================================================================
-- bkz. PermissionNode.java sınıf yorumu - `"key"` çift tırnaklı verildi (KEY, ANSI SQL:2016'da
-- ayrılmış bir sözcük olduğundan, PostgreSQL'de ayrılmamış olsa bile JPA/Hibernate'in ürettiği
-- SQL'le BİREBİR aynı, kesin bir eşleşme için savunmacı bir tercih).
CREATE TABLE IF NOT EXISTS permissions (
    id BIGSERIAL PRIMARY KEY,
    parent_id BIGINT REFERENCES permissions(id) ON DELETE CASCADE,
    level VARCHAR(10) NOT NULL,
    "key" VARCHAR(100) NOT NULL UNIQUE,
    label VARCHAR(200) NOT NULL,
    module VARCHAR(50),
    sort_order INT NOT NULL DEFAULT 0
);

INSERT INTO permissions (id, parent_id, level, "key", label, module, sort_order) VALUES
    (1, NULL, 'MODULE', 'SALES', 'Satış Yönetimi', 'SALES', 1),
    (2, 1, 'PAGE', 'SALES.INVOICES', 'Fatura Listesi', 'SALES', 1),
    (3, 2, 'BUTTON', 'BTN_INVOICE_DELETE', 'Fatura Sil', 'SALES', 1),
    (4, 2, 'BUTTON', 'BTN_INVOICE_SEND_GIB', 'GİB''e Gönder', 'SALES', 2),
    (5, 2, 'TAB', 'SALES.INVOICES.COST_MARGIN', 'Maliyet / Kâr Marjı Kartı', 'SALES', 3),
    (6, 1, 'PAGE', 'SALES.CUSTOMERS', 'Müşteri Listesi', 'SALES', 2),
    (7, 1, 'PAGE', 'SALES.DELIVERY_NOTES', 'İrsaliye Listesi', 'SALES', 3),
    (8, NULL, 'MODULE', 'PURCHASE', 'Satın Alma Yönetimi', 'PURCHASE', 2),
    (9, 8, 'PAGE', 'PURCHASE.INVOICES', 'Satın Alma Faturaları', 'PURCHASE', 1),
    (10, 8, 'PAGE', 'PURCHASE.SUPPLIERS', 'Tedarikçi Listesi', 'PURCHASE', 2),
    (11, NULL, 'MODULE', 'INVENTORY', 'Stok Yönetimi', 'INVENTORY', 3),
    (12, 11, 'PAGE', 'INVENTORY.PRODUCTS', 'Ürün Listesi', 'INVENTORY', 1),
    (13, 11, 'PAGE', 'INVENTORY.WAREHOUSES', 'Depo Listesi', 'INVENTORY', 2),
    (14, NULL, 'MODULE', 'FINANCE', 'Finans Yönetimi', 'FINANCE', 4),
    (15, 14, 'PAGE', 'FINANCE.TRANSACTIONS', 'Tahsilat/Ödeme Listesi', 'FINANCE', 1),
    (16, 15, 'BUTTON', 'BTN_PAYMENT_CANCEL', 'Ödeme İptal Et', 'FINANCE', 1),
    (17, 14, 'PAGE', 'FINANCE.ACCOUNTS', 'Kasa/Banka Listesi', 'FINANCE', 2),
    (18, NULL, 'MODULE', 'ACCOUNTING', 'Muhasebe', 'ACCOUNTING', 5),
    (19, 18, 'PAGE', 'ACCOUNTING.JOURNAL_ENTRIES', 'Yevmiye Fiş Listesi', 'ACCOUNTING', 1),
    (20, 19, 'BUTTON', 'BTN_JOURNAL_POST', 'Fişi Postala', 'ACCOUNTING', 1),
    (21, NULL, 'MODULE', 'HR', 'İnsan Kaynakları', 'HR', 6),
    (22, 21, 'PAGE', 'HR.EMPLOYEES', 'Personel Listesi', 'HR', 1),
    (23, NULL, 'MODULE', 'USERS', 'Kullanıcı Yönetimi', 'USERS', 7),
    (24, 23, 'PAGE', 'USERS.LIST', 'Kullanıcı Listesi', 'USERS', 1),
    (25, 24, 'BUTTON', 'BTN_USER_INVITE', 'Kullanıcı Davet Et', 'USERS', 1),
    (26, 24, 'BUTTON', 'BTN_USER_FORCE_LOGOUT', 'Oturumları Kapat', 'USERS', 2),
    (27, 23, 'PAGE', 'USERS.ROLES', 'Rol ve İzin Yönetimi', 'USERS', 2),
    (28, 23, 'PAGE', 'USERS.SECURITY_SETTINGS', 'Şifre Politikası ve Güvenlik Ayarları', 'USERS', 3),
    (29, 23, 'PAGE', 'USERS.AUDIT_LOGS', 'Denetim İzi ve Güvenlik Hareket Logları', 'USERS', 4),
    (30, NULL, 'MODULE', 'SYSTEM', 'Sistem', 'SYSTEM', 8),
    (31, 30, 'PAGE', 'SYSTEM.CONTROL_PANEL', 'Kontrol Paneli', 'SYSTEM', 1),
    (32, NULL, 'BUTTON', 'BTN_EXPORT_EXCEL', 'Excel Dışa Aktar (Genel)', NULL, 9)
ON CONFLICT (id) DO NOTHING;
-- id sekansini elle girilen degerlerin ustune tasi (sonraki admin-eklenen izinler catismasin).
SELECT setval(pg_get_serial_sequence('permissions', 'id'), (SELECT MAX(id) FROM permissions));

-- =====================================================================================
-- 4. role_permissions - hangi rolun hangi izin dugumune sahip oldugu.
-- ADMIN rolu TUM dugumlere sahip tohumlanir (ayrica PermissionService'teki gibi kod
-- seviyesinde de her zaman true kabul edilir - bkz. UserPermissionService#hasPermission).
-- =====================================================================================
-- bkz. RoleModulePermission.java'daki AYNI, "dogal bilesik anahtar yerine surrogate id"
-- deseni (basit JPA mapping icin) - benzersizlik ayri bir UNIQUE kisitla korunur.
CREATE TABLE IF NOT EXISTS role_permissions (
    id BIGSERIAL PRIMARY KEY,
    role_id BIGINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_id BIGINT NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    UNIQUE (role_id, permission_id)
);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p WHERE r.code = 'ADMIN' AND r.company_id = 1
ON CONFLICT DO NOTHING;
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code = 'MANAGER' AND r.company_id = 1 AND p."key" NOT IN ('USERS.SECURITY_SETTINGS', 'BTN_USER_FORCE_LOGOUT')
ON CONFLICT DO NOTHING;

-- =====================================================================================
-- 5. user_role_assignments - kullanici <-> rol coktan-coke (GOREV'in "Rol(ler)" cogul
-- ifadesi - tek bir kullaniciya birden fazla rol atanabilir). Mevcut `users.role` (tekil
-- enum) GERIYE DONUK UYUMLULUK icin KORUNDU (eski RBAC bunu okumaya devam eder) - her
-- kullanicinin mevcut `role`u BURADA da "birincil rol" olarak otomatik tohumlanir.
-- =====================================================================================
CREATE TABLE IF NOT EXISTS user_role_assignments (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id BIGINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    UNIQUE (user_id, role_id)
);

INSERT INTO user_role_assignments (user_id, role_id)
SELECT u.id, r.id FROM users u JOIN roles r ON r.code = u.role AND r.company_id = u.company_id
ON CONFLICT DO NOTHING;

-- =====================================================================================
-- 6. user_permission_overrides - GOREV bolum 9.A "Özel İzin Overwrite (Granüler
-- İstisnalar)": rolden BAGIMSIZ, kisiye ozel ek izin (granted=true) veya kisitlama
-- (granted=false, rolden gelen izni GERI ALIR).
-- =====================================================================================
CREATE TABLE IF NOT EXISTS user_permission_overrides (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    permission_id BIGINT NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    granted BOOLEAN NOT NULL,
    UNIQUE (user_id, permission_id)
);

-- =====================================================================================
-- 7. user_sessions - GOREV bolum 9.C/9.E "Oturum Güvenliği" / "Aktif Cihazlar ve
-- Oturumlar": her basarili login'de bir satir acilir (JWT'nin `sid` claim'i buradaki
-- id'ye karsilik gelir); JwtAuthenticationFilter her istekte bu satirin revoked_at'inin
-- NULL oldugunu dogrular - "Bu Cihazdan Cik"/"Diger Tum Cihazlari Kapat" bu satiri
-- revoked_at ile isaretler, JWT hala GECERLI SURESI icinde olsa bile ANINDA reddedilir.
-- =====================================================================================
CREATE TABLE IF NOT EXISTS user_sessions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_label VARCHAR(200),
    ip_address VARCHAR(64),
    user_agent TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    last_seen_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMP,
    revoked_reason VARCHAR(100)
);
CREATE INDEX IF NOT EXISTS idx_user_sessions_user ON user_sessions (user_id, revoked_at);

-- =====================================================================================
-- 8. audit_logs genisletmeleri - GOREV bolum 9.D "SIEM İzleme": IP/cihaz, eylem tipi,
-- eski/yeni JSON gövde (diff viewer icin). Mevcut write(...)/critical(...)/info(...)
-- imzalari DEGISMEDI (bkz. AuditLogService) - yeni alanlar opsiyonel/nullable, mevcut
-- cagri siteleri (PaymentController vb.) ETKILENMEZ.
-- =====================================================================================
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS ip_address VARCHAR(64);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS user_agent TEXT;
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS action_type VARCHAR(30);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS module VARCHAR(50);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS page VARCHAR(100);
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS entity_before TEXT;
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS entity_after TEXT;
CREATE INDEX IF NOT EXISTS idx_audit_logs_action_type ON audit_logs (company_id, action_type, created_at DESC);

-- =====================================================================================
-- 9. security-settings parametreleri (GOREV bolum 9.C) - mevcut system_parameters/
-- Kontrol Paneli altyapisina AYNEN eklenir (yeni bir tablo GEREKMEDI - bu proje zaten
-- boyle bir parametrik altyapiyi kanitlanmis sekilde tasiyor, bkz. ParameterCard.tsx).
-- =====================================================================================
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES
    (1, 'SYSTEM', 'SEC_MIN_PASSWORD_LENGTH', 'INTEGER', '8', 'Şifrelerde zorunlu minimum karakter uzunluğu.', true, 'Minimum Şifre Uzunluğu', '', 'karakter'),
    (1, 'SYSTEM', 'SEC_REQUIRE_UPPERCASE', 'BOOLEAN', 'true', 'Şifrede en az bir büyük harf zorunlu olsun.', true, 'Büyük Harf Zorunlu', '', ''),
    (1, 'SYSTEM', 'SEC_REQUIRE_LOWERCASE', 'BOOLEAN', 'true', 'Şifrede en az bir küçük harf zorunlu olsun.', true, 'Küçük Harf Zorunlu', '', ''),
    (1, 'SYSTEM', 'SEC_REQUIRE_DIGIT', 'BOOLEAN', 'true', 'Şifrede en az bir rakam zorunlu olsun.', true, 'Rakam Zorunlu', '', ''),
    (1, 'SYSTEM', 'SEC_REQUIRE_SPECIAL_CHAR', 'BOOLEAN', 'false', 'Şifrede en az bir özel karakter (!@#$... vb.) zorunlu olsun.', true, 'Özel Karakter Zorunlu', '', ''),
    (1, 'SYSTEM', 'SEC_PASSWORD_EXPIRY_DAYS', 'INTEGER', '90', 'Bu süre dolunca kullanıcıdan ilk girişte şifre yenilemesi istenir (0 = kapalı).', true, 'Şifre Yenileme Periyodu', '', 'gün'),
    (1, 'SYSTEM', 'SEC_MAX_LOGIN_ATTEMPTS', 'INTEGER', '5', 'Bu sayıda ardışık hatalı denemeden sonra hesap geçici kilitlenir.', true, 'Maksimum Hatalı Deneme', '', 'deneme'),
    (1, 'SYSTEM', 'SEC_LOCKOUT_MINUTES', 'INTEGER', '15', 'Hesap kilitlendiğinde bu süre boyunca giriş engellenir.', true, 'Hesap Kilitleme Süresi', '', 'dakika'),
    (1, 'SYSTEM', 'SEC_SESSION_TIMEOUT_MINUTES', 'INTEGER', '30', 'Bu süre işlem yapılmazsa oturum sonlandırılır (frontend inaktivite takibi).', true, 'Oturum Zaman Aşımı (Inactivity)', '', 'dakika'),
    (1, 'SYSTEM', 'SEC_CONCURRENT_SESSION_LIMIT', 'INTEGER', '0', 'Bir kullanıcının aynı anda açık tutabileceği maksimum oturum/cihaz sayısı (0 = sınırsız).', true, 'Eşzamanlı Oturum Sınırı', '', 'oturum'),
    (1, 'SYSTEM', 'SEC_TOTP_ENABLED', 'BOOLEAN', 'true', 'Kapatılırsa kullanıcılar 2FA (Authenticator App) kuramaz/zorunlu tutulamaz.', true, '2FA (TOTP) Özelliği Açık', '', '')
ON CONFLICT DO NOTHING;
