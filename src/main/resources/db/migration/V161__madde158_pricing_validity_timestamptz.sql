-- bkz. PROGRESS madde 158 F5 (spec §3 S7 - "Expiration at Midnight / Timezone Handling")
-- Fiyat listesi ve cari sözleşme geçerlilik sütunlarını TIMESTAMPTZ'e çevir: saklanan değer
-- artık kesin bir AN'dır (naive local time DEĞİL). Mevcut naive değerler sunucunun çalıştığı
-- yerel saat (Europe/Istanbul) olarak yorumlanıp UTC'ye sabitlenir.
ALTER TABLE price_lists
    ALTER COLUMN valid_from TYPE timestamptz USING valid_from AT TIME ZONE 'Europe/Istanbul';
ALTER TABLE price_lists
    ALTER COLUMN valid_to   TYPE timestamptz USING valid_to   AT TIME ZONE 'Europe/Istanbul';

ALTER TABLE commercial_agreements
    ALTER COLUMN valid_from TYPE timestamptz USING valid_from AT TIME ZONE 'Europe/Istanbul';
ALTER TABLE commercial_agreements
    ALTER COLUMN valid_to   TYPE timestamptz USING valid_to   AT TIME ZONE 'Europe/Istanbul';

COMMENT ON COLUMN price_lists.valid_to IS
  'madde 158 F5: TIMESTAMPTZ (kesin an). Pricing Engine bugun tarihli belgelerde gercek zaman-damgali kiyas yapar.';
COMMENT ON COLUMN commercial_agreements.valid_to IS
  'madde 158 F5: TIMESTAMPTZ (kesin an). Pricing Engine bugun tarihli belgelerde gercek zaman-damgali kiyas yapar.';
