-- =====================================================================
-- bkz. PROGRESS madde 144/2 - Dinamik Döviz Kur Yönetimi & TCMB Otomasyonu.
--
-- Karar (kullanıcı onayı): para birimleri AYRI bir `currencies` tablosuna
-- taşınmaz - mevcut `master_data_items` (CURRENCY kategorisi) genişletilir.
--   * `is_active = true`  → "takip edilen" (TCMB senkronizasyonuna dahil)
--   * `is_active = false` → pasif / kullanımdan kaldırılmış (soft-delete)
--   * `is_system_currency = true` → TRY; pasife alınamaz / silinemez.
--
-- `exchange_rates` şeması DEĞİŞMEZ (V37 + madde 135'in 4'lü kur seti yeterli).
-- Kurlar artık YALNIZCA servis (TcmbExchangeRateService) tarafından yazılır -
-- manuel giriş ucu (POST /api/exchange-rates) kaldırıldı.
-- =====================================================================

ALTER TABLE master_data_items
    ADD COLUMN IF NOT EXISTS is_system_currency BOOLEAN NOT NULL DEFAULT false;

-- TRY her şirkette sistem para birimi (silinemez/pasife alınamaz).
UPDATE master_data_items
   SET is_system_currency = true, is_active = true, updated_at = now()
 WHERE category = 'CURRENCY' AND upper(code) = 'TRY';

-- Takip listesine EKLENEBİLECEK ek TCMB para birimleri - PASİF başlar; kullanıcı
-- "Takip Edilecek Para Birimi Ekle" ile aktive edip ilk kurları çeker.
INSERT INTO master_data_items (company_id, category, code, name, extra_text, is_active, is_system_currency, display_order, created_at, updated_at)
SELECT DISTINCT m.company_id, 'CURRENCY', v.code, v.cname, v.sym, false, false, v.ord, now(), now()
  FROM master_data_items m
  CROSS JOIN (VALUES
      ('CHF', 'İsviçre Frangı',           'CHF', 20),
      ('JPY', 'Japon Yeni',               'JPY', 21),
      ('CAD', 'Kanada Doları',            'CAD', 22),
      ('AUD', 'Avustralya Doları',        'AUD', 23),
      ('SEK', 'İsveç Kronu',              'SEK', 24),
      ('NOK', 'Norveç Kronu',             'NOK', 25),
      ('DKK', 'Danimarka Kronu',          'DKK', 26),
      ('RUB', 'Rus Rublesi',              'RUB', 27),
      ('CNY', 'Çin Yuanı',                'CNY', 28),
      ('SAR', 'Suudi Arabistan Riyali',   'SAR', 29),
      ('AED', 'BAE Dirhemi',              'AED', 30),
      ('KWD', 'Kuveyt Dinarı',            'KWD', 31),
      ('BGN', 'Bulgar Levası',            'BGN', 32),
      ('RON', 'Rumen Leyi',               'RON', 33)
  ) AS v(code, cname, sym, ord)
 WHERE m.category = 'CURRENCY'
   AND NOT EXISTS (
        SELECT 1 FROM master_data_items x
         WHERE x.company_id = m.company_id AND x.category = 'CURRENCY' AND upper(x.code) = v.code
   );
