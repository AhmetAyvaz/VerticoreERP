-- KVKK aydınlatma ve ticari elektronik ileti (6563 / İYS) izin kaydı: onay + tarih (kim/ne zaman izin verdi kanıtı).
ALTER TABLE customers ADD COLUMN IF NOT EXISTS commercial_message_consent BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE customers ADD COLUMN IF NOT EXISTS commercial_message_consent_date DATE;
ALTER TABLE customers ADD COLUMN IF NOT EXISTS kvkk_notice_date DATE;
