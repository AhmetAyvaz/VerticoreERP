-- bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm E - Tahsilat/Ödeme'ye döviz desteği.
-- currency: seçilen Kasa/Banka/POS hesabının para birimi (TRY dışıysa amount/grossAmount/
-- commissionAmount/bankFeeAmount bu para biriminde tutulur). exchange_rate: TRY değilse ödeme
-- tarihindeki TCMB satış kuru snapshot'ı.
ALTER TABLE payments ADD COLUMN IF NOT EXISTS currency VARCHAR(3) NOT NULL DEFAULT 'TRY';
ALTER TABLE payments ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(18,6);
