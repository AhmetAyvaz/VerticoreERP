-- bkz. PROGRESS madde 158 F4 (spec §3 S6 - "VAT (Tax) Included vs. Excluded")
-- Fiyat listesi ve cari sözleşme fiyatları KDV DAHİL mi girildi? Pricing Engine tüm fiyatları
-- içeride KDV HARİÇ olarak normalize eder; KDV belge başlık düzeyinde eklenir.
-- Mevcut tüm kayıtlar KDV HARİÇ varsayılır (default false) -> sıfır davranış değişikliği.
ALTER TABLE price_lists ADD COLUMN vat_included BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE commercial_agreements ADD COLUMN vat_included BOOLEAN NOT NULL DEFAULT false;

COMMENT ON COLUMN price_lists.vat_included IS
  'madde 158 F4: true = liste birim fiyatlari KDV DAHIL girildi; engine KDV haric normalize eder.';
COMMENT ON COLUMN commercial_agreements.vat_included IS
  'madde 158 F4: true = sozlesme FIXED_PRICE kural degerleri KDV DAHIL; engine KDV haric normalize eder.';
