-- bkz. ISLETME_KURULUM_BULGULARI.md madde 10 - "yalnızca platform" hesapları (superadmin vb.,
-- users.platform_only = true) şablon şirkete (id=1, "Demo Ticaret A.Ş.") bağlıydı; bu yüzden
-- şablon şirket HİÇBİR ZAMAN kalıcı silinemiyordu (platform hesabını silmeden bir şirket
-- silinemez). Bu migration, hiçbir kurulum/klonlama/raporlama akışına dahil OLMAYAN, gerçek bir
-- işletmeyi temsil ETMEYEN, kapalı (status=CLOSED) tek bir "Platform Ekibi" şirketi açar ve
-- MEVCUT platform-only kullanıcıları buraya taşır. Platform paneli girişi (AuthController
-- #completePlatformLogin) oturumu/JWT'yi companyId=null ile açar; bu şirketin durumu login akışını
-- HİÇBİR ŞEKİLDE ETKİLEMEZ - yalnızca users.company_id FK zorunluluğunu (NOT NULL) karşılar.

ALTER TABLE companies ADD COLUMN is_platform_home BOOLEAN NOT NULL DEFAULT false;

INSERT INTO companies (name, status, is_template, is_platform_home, default_currency, created_at)
VALUES ('Platform Ekibi (Sistem)', 'CLOSED', false, true, 'TRY', now());

UPDATE users
SET company_id = (SELECT id FROM companies WHERE is_platform_home = true)
WHERE platform_only = true;
