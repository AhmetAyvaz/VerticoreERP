-- =====================================================================
-- [YENI - Faz 1 ek gorev 12] Ilk oturum acma icin demo bir ADMIN
-- kullanicisi. Kullanici olusturma uc noktasi (POST /api/users) da
-- kimlik dogrulama gerektirdiginden ("tavuk-yumurta" sorunu), en az bir
-- ADMIN'in migration ile var olmasi gerekir.
--
-- Kullanici adi: admin
-- Parola      : admin123  (SADECE GELISTIRME/DEMO ICIN - production'da
--                mutlaka degistirilmeli ya da bu migration kaldirilmali)
-- =====================================================================
INSERT INTO users (company_id, username, full_name, role, password_hash, is_active)
VALUES (1, 'admin', 'Sistem Yoneticisi', 'ADMIN', '$2a$10$e32tfCFWq.bgLCi27SI/8.DDmJUj6lVAiVBNZc7miUVRYs.lF5Yje', true)
ON CONFLICT DO NOTHING;
