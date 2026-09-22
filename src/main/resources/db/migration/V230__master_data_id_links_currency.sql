-- =====================================================================
-- Muhasebe Hesap Tanimlari - Asama 2 devami (Para Birimi): field_definitions'ta gercekten
-- kullanicinin secebilecegi bir "currency" alani olan TEK TEK 6 ekran/tablo (digerleri - Teklif/
-- Siparis/Fiyat Listesi/Cek-Senet vb. - ya carinin/faturanin para birimini kopyalar ya da
-- field_definitions'ta ayri bir dropdown satiri yok, kapsam disi):
--   customers, suppliers, cash_bank_accounts, invoices, purchase_invoices, products.
-- V229'daki AYNI ilke: metin kolonu (currency) KALIR, currency_id (master_data_items.id, CURRENCY)
-- her yazimda MasterDataLinkResolver ile birlikte eslenir. Ayrica: urun kartindaki "Para Birimi"
-- alani hala V17-oncesi SABIT liste (dropdown_options='TRY,USD,EUR,GBP') kullaniyordu - digerleriyle
-- AYNI MASTER:CURRENCY sentinel'ine gecirilir (kullanicinin Para Birimleri Kurulum ekranina
-- ekledigi/pasife aldigi bir para birimi artik urun kartinda da otomatik yansir).
-- =====================================================================

ALTER TABLE customers ADD COLUMN currency_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE suppliers ADD COLUMN currency_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE cash_bank_accounts ADD COLUMN currency_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE invoices ADD COLUMN currency_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE purchase_invoices ADD COLUMN currency_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE products ADD COLUMN currency_id BIGINT REFERENCES master_data_items(id);

UPDATE customers c SET currency_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = c.company_id AND m.category = 'CURRENCY' AND upper(btrim(m.code)) = upper(btrim(c.currency))
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE c.currency IS NOT NULL AND btrim(c.currency) <> '';

UPDATE suppliers s SET currency_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = s.company_id AND m.category = 'CURRENCY' AND upper(btrim(m.code)) = upper(btrim(s.currency))
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE s.currency IS NOT NULL AND btrim(s.currency) <> '';

UPDATE cash_bank_accounts a SET currency_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = a.company_id AND m.category = 'CURRENCY' AND upper(btrim(m.code)) = upper(btrim(a.currency))
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE a.currency IS NOT NULL AND btrim(a.currency) <> '';

UPDATE invoices i SET currency_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = i.company_id AND m.category = 'CURRENCY' AND upper(btrim(m.code)) = upper(btrim(i.currency))
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE i.currency IS NOT NULL AND btrim(i.currency) <> '';

UPDATE purchase_invoices pi SET currency_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = pi.company_id AND m.category = 'CURRENCY' AND upper(btrim(m.code)) = upper(btrim(pi.currency))
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE pi.currency IS NOT NULL AND btrim(pi.currency) <> '';

UPDATE products p SET currency_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = p.company_id AND m.category = 'CURRENCY' AND upper(btrim(m.code)) = upper(btrim(p.currency))
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE p.currency IS NOT NULL AND btrim(p.currency) <> '';

UPDATE field_definitions
SET dropdown_options = 'MASTER:CURRENCY', updated_at = now()
WHERE screen_key = 'inventory.products.form' AND field_key = 'currency';
