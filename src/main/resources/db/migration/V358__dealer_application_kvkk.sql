-- bkz. PROGRESS Faz T / T15 - bayi başvurusunda KVKK aydınlatma metni onayı sunucuda kaydedilir.
-- Başvurunun henüz hesabı olmadığı için storefront_consents kullanılamaz (account_id zorunlu); ispat başvuru satırında tutulur.
-- Eski başvurularda alanlar boştur (onay o dönemde alınmadı).
ALTER TABLE dealer_applications
    ADD COLUMN kvkk_accepted_at TIMESTAMP,
    ADD COLUMN kvkk_text_hash VARCHAR(64),
    ADD COLUMN kvkk_ip VARCHAR(45);
