-- =====================================================================
-- [YENI - Faz 1 ek gorev 12] SS13'teki users tablosunda parola alani
-- tanimli degildi; JWT tabanli kimlik dogrulama icin gereken minimum
-- kimlik bilgisi burada eklenir. Var olan demo kullanicilar (varsa)
-- devre disi kalmasin diye NULL'a izin verilir; API uzerinden olusturulan
-- kullanicilarda zorunlu tutulur.
-- =====================================================================
ALTER TABLE users ADD COLUMN password_hash VARCHAR(255);

-- Giris (login) sorgusu username'e gore tekil sonuc bekler; SS13'te
-- tanimli degildi (bkz. system_parameters icin ayni sinif duzeltme, V1).
CREATE UNIQUE INDEX ux_users_username ON users(username);
