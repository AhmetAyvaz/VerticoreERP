-- bkz. PROGRESS madde 158 F3 (spec §3 S3 - "Currency Mismatch & Rate Fixation")
-- Fiyat listesine opsiyonel sabit kur kilidi. NULL ise Pricing Engine günlük TCMB kurunu
-- kullanır (mevcut davranış); doluysa liste para birimi -> belge para birimi çevriminde bu
-- kilitli kur uygulanır.
ALTER TABLE price_lists ADD COLUMN fixed_exchange_rate NUMERIC(18,6);

COMMENT ON COLUMN price_lists.fixed_exchange_rate IS
  'madde 158 F3: NULL = gunluk TCMB kuru. Doluysa liste para birimi -> belge para birimi cevriminde kilitli kur.';
