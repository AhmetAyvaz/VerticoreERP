-- bkz. Faz S / S5d - kayıtlı kart: iyzico "cardUserKey" (kart verisi DEĞİL, sağlayıcıdaki kart cüzdanına işaretçi). Ödeme sayfası bu anahtarla kayıtlı kartları gösterir.
-- Hesap silinince temizlenir.
ALTER TABLE storefront_accounts ADD COLUMN card_user_key VARCHAR(100);
