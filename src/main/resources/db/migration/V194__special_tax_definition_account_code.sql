-- bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi. Özel Vergi Tanımı OPSİYONEL
-- olarak kendi muhasebe hesap kodunu taşıyabilir (Kasa/Banka'daki accountCode ile AYNI desen) -
-- boşsa SpecialTaxAccountRouter varsayılan 360.05'e düşer, mevcut davranış AYNEN sürer.

ALTER TABLE special_tax_definitions ADD COLUMN IF NOT EXISTS account_code VARCHAR(20);

-- bkz. aynı yorum - kalemin HANGİ tanımdan geldiği (tanım-bazlı hesap kırılımı için,
-- specialTaxAmount tek başına bunu taşımıyordu).
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS special_tax_code VARCHAR(30);
