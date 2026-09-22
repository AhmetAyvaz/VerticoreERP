-- =====================================================================
-- Muhasebe Hesap Tanimlari arastirmasi (docs/muhasebe-hesap-tanimlari-tasarim.md) - kullanici
-- karari: master_data_items'a bagli alanlar duz metin/kod DEGIL, gercek veritabani id'siyle
-- baglanmali (Birim Tanimlama'daki unit_id ile AYNI ilke - bkz. V221). Bu migration Asama 1:
-- Vergi Dairesi (customers/suppliers), Odeme Yontemi (payments), Fatura Tipi (invoices/
-- purchase_invoices). Metin/kod kolonlari (tax_office, payment_method, invoice_type) KALIR -
-- degismeyen, mevcut ekranlarin/e-Fatura XML'inin okudugu teknik anahtar; backend her yazimda
-- id ile birlikte esler (Asama 2'de Para Birimi + KDV Orani icin ayni desen tekrarlanacak).
-- Composite FK (company_id, id) dogal olmadigindan uygulama katmaninda (controller) sirket
-- eslesmesi dogrulanir - unit_id/secondary_unit_id ile AYNI desen.
-- =====================================================================

ALTER TABLE customers ADD COLUMN tax_office_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE suppliers ADD COLUMN tax_office_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE payments ADD COLUMN payment_method_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE invoices ADD COLUMN invoice_type_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE purchase_invoices ADD COLUMN invoice_type_id BIGINT REFERENCES master_data_items(id);

-- Geri doldurma: ad/kod eslesen (sirket-bazli, aktif oncelikli, coklu eslesmede en dusuk id)
-- master_data_items satirina baglanir. Eslesme yoksa id NULL kalir (eski/serbest metin veri
-- bozulmaz - yalnizca id baglantisi eksik kalir, metin alani aynen calismaya devam eder).
UPDATE customers c
   SET tax_office_id = (
        SELECT m.id FROM master_data_items m
         WHERE m.company_id = c.company_id AND m.category = 'TAX_OFFICE'
           AND lower(btrim(m.name)) = lower(btrim(c.tax_office))
         ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE c.tax_office IS NOT NULL AND btrim(c.tax_office) <> '';

UPDATE suppliers s
   SET tax_office_id = (
        SELECT m.id FROM master_data_items m
         WHERE m.company_id = s.company_id AND m.category = 'TAX_OFFICE'
           AND lower(btrim(m.name)) = lower(btrim(s.tax_office))
         ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE s.tax_office IS NOT NULL AND btrim(s.tax_office) <> '';

UPDATE payments p
   SET payment_method_id = (
        SELECT m.id FROM master_data_items m
         WHERE m.company_id = p.company_id AND m.category = 'PAYMENT_TYPE'
           AND upper(btrim(m.code)) = upper(btrim(p.payment_method))
         ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE p.payment_method IS NOT NULL AND btrim(p.payment_method) <> '';

UPDATE invoices i
   SET invoice_type_id = (
        SELECT m.id FROM master_data_items m
         WHERE m.company_id = i.company_id AND m.category = 'INVOICE_TYPE'
           AND upper(btrim(m.code)) = upper(btrim(i.invoice_type))
         ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE i.invoice_type IS NOT NULL AND btrim(i.invoice_type) <> '';

UPDATE purchase_invoices pi
   SET invoice_type_id = (
        SELECT m.id FROM master_data_items m
         WHERE m.company_id = pi.company_id AND m.category = 'INVOICE_TYPE'
           AND upper(btrim(m.code)) = upper(btrim(pi.invoice_type))
         ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE pi.invoice_type IS NOT NULL AND btrim(pi.invoice_type) <> '';
