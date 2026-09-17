-- bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm F - Kasa/Banka İç Transfer (Virman)
-- çapraz para birimi desteği. target_amount: kaynak/hedef para birimi farklıysa hedef hesaba
-- GERÇEKTEN geçen native tutar (kullanıcı onaylı, kör otomatik çevirme yok). exchange_rate:
-- kaynak hesabın para birimi TRY değilse transfer tarihindeki TCMB satış kuru snapshot'ı.
ALTER TABLE internal_transfers ADD COLUMN IF NOT EXISTS target_amount NUMERIC(18,2);
ALTER TABLE internal_transfers ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(18,6);
