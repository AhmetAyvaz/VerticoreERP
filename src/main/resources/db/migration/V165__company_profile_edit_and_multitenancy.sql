-- bkz. madde 159 devam (kullanıcı direktifi) — Çoklu Şirket FAZ 1: Şirket Profili artık
-- düzenlenebilir (V42'de "Kurulum ekranı kapsam dışı" notuyla salt-okunur bırakılmıştı).
-- 1) GİB UBL-TR AccountingSupplierParty'de şimdiye kadar HARDCODED "Türkiye" olarak giden
--    Country alanı artık şirket bazlı gerçek bir alan.
ALTER TABLE companies ADD COLUMN country varchar(100) NOT NULL DEFAULT 'Türkiye';

-- 2) Çoklu Şirket FAZ 3 (kullanıcı kararı: "A seçeneği" — kullanıcı-şirket ilişkisi basit kalır,
--    her kişi ilgili şirkette AYRI bir hesapla tanımlanır). Yeni şirket oluşturma / şirketler
--    listesi ekranı normal, company_id'ye bağımlı RBAC matrisinin DIŞINDA kalan, platformun
--    tamamını gören ayrı bir yetki gerektirir — mevcut `roles`/`role_permissions` tamamen
--    company_id bazlı olduğundan (bkz. roles.company_id NOT NULL) bunu temsil edemez.
ALTER TABLE users ADD COLUMN is_platform_admin boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN companies.country IS 'madde 159 — GİB UBL-TR AccountingSupplierParty/PostalAddress/Country. Öncesinde sendToGib içinde hardcoded "Türkiye" idi.';
COMMENT ON COLUMN users.is_platform_admin IS 'madde 159 — normal (company_id bazlı) roles/role_permissions matrisinin DIŞINDA, şirket oluşturma/şirketler listesi gibi platform-geneli ekranlara erişim. Normal ADMIN rolünden BAĞIMSIZ, ayrıca işaretlenir.';

-- İlk kurulumdaki "admin" (id=1) kullanıcısı - platform-geneli ekranlara erişebilecek İLK kişi
-- olmalı, aksi halde yeni şirket oluşturma ekranına kimse erişemez.
UPDATE users SET is_platform_admin = true WHERE username = 'admin';
