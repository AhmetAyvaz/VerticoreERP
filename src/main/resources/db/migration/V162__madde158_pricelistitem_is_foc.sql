-- bkz. PROGRESS madde 158 F6 (spec §3 S9 - "Zero Price / Free Gift (FOC) Safeguard")
-- Fiyat listesi satırında AÇIK 0.00 fiyat = bedelsiz/FOC kalem mi? is_foc = false iken 0 fiyat
-- girilirse PriceListService kayıt sırasında güvenlik uyarısıyla reddeder (yanlışlıkla girilen
-- 0 ile bilinçli bedelsiz kalem ayrışır). is_foc = true kalemler Pricing Engine'de min-fiyat/
-- marj doğrulamasını by-pass eder ("Bedelsiz" rozeti).
ALTER TABLE price_list_items ADD COLUMN is_foc BOOLEAN NOT NULL DEFAULT false;

COMMENT ON COLUMN price_list_items.is_foc IS
  'madde 158 F6: true = acik bedelsiz/FOC kalem (0 fiyat kasitli). false + 0 fiyat -> kayit reddedilir.';
