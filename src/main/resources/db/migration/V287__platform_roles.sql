-- Platform ekibi rolleri (şirket rol şablonlarından AYRI - bkz. PlatformRoleTemplatesPage sınıf yorumu, o şirketlere
-- kopyalanan roller içindir). Platform personelinin kendisi için: hangi platform işlemlerini yapabilir, destek
-- oturumu (şirket adına giriş) açabilir mi.
CREATE TABLE IF NOT EXISTS platform_roles (
    code        VARCHAR(30)  PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    permissions VARCHAR(500) NOT NULL,          -- virgülle ayrılmış anahtar listesi veya 'ALL'
    can_support BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order  INT          NOT NULL DEFAULT 0
);

INSERT INTO platform_roles (code, name, permissions, can_support, sort_order) VALUES
    ('SUPER_ADMIN', 'Süper Yönetici', 'ALL', TRUE, 1),
    ('DESTEK_UZMANI', 'Destek Uzmanı', 'COMPANIES_VIEW,COMPANIES_MANAGE,SUPPORT', TRUE, 2),
    ('IZLEYICI', 'İzleyici (salt okunur)', 'COMPANIES_VIEW', FALSE, 3)
ON CONFLICT (code) DO NOTHING;

ALTER TABLE users ADD COLUMN IF NOT EXISTS platform_role_code VARCHAR(30) REFERENCES platform_roles(code);

-- Var olan platform yöneticileri geriye dönük uyumluluk için Süper Yönetici sayılır.
UPDATE users SET platform_role_code = 'SUPER_ADMIN' WHERE is_platform_admin = TRUE AND platform_role_code IS NULL;
