-- =====================================================================
-- Muhasebe Hesap Tanimlari - KDV Orani (VAT_RATE) izleme id'si (kullanici karari, V228/V229/
-- V230'dan FARKLI ilke): KDV orani satir kaleminde SAYISAL deger olarak saklanir ve HER ZAMAN
-- o kalemin BIREBIR yasal/hesaplama kaynagi olarak KALIR - vat_rate_id yalnizca "satir
-- olusturuldugunda hangi katalog satiri secilmisti" izleme/raporlama amaclidir, ASLA
-- hesaplamanin kaynagi degildir. Katalogda bir oran (ornegin %20) sonradan degistirilse/pasife
-- alinsa bile GECMIS satirlarin ne sayisal degeri ne de vat_rate_id'si degisir/yeniden hesaplanir.
--
-- Kapsam, field_definitions'ta gercekten MASTER:VAT_RATE dropdown'i olan 3 tabloyla sinirli:
-- invoice_items.vat_rate (sales.invoices.form + sales.van_sales.form altindan gelen faturalar),
-- purchase_invoice_items.vat_rate (purchases.invoices.form),
-- products.sales_vat_rate / products.purchase_vat_rate (inventory.products.form varsayilanlari).
-- =====================================================================

ALTER TABLE invoice_items ADD COLUMN vat_rate_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE purchase_invoice_items ADD COLUMN vat_rate_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE products ADD COLUMN sales_vat_rate_id BIGINT REFERENCES master_data_items(id);
ALTER TABLE products ADD COLUMN purchase_vat_rate_id BIGINT REFERENCES master_data_items(id);

UPDATE invoice_items ii SET vat_rate_id = (
    SELECT m.id FROM master_data_items m
     JOIN invoices i ON i.id = ii.invoice_id
     WHERE m.company_id = i.company_id AND m.category = 'VAT_RATE'
       AND m.code ~ '^[0-9]+(\.[0-9]+)?$' AND m.code::numeric = ii.vat_rate
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE ii.vat_rate IS NOT NULL;

UPDATE purchase_invoice_items pii SET vat_rate_id = (
    SELECT m.id FROM master_data_items m
     JOIN purchase_invoices pi ON pi.id = pii.purchase_invoice_id
     WHERE m.company_id = pi.company_id AND m.category = 'VAT_RATE'
       AND m.code ~ '^[0-9]+(\.[0-9]+)?$' AND m.code::numeric = pii.vat_rate
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE pii.vat_rate IS NOT NULL;

UPDATE products p SET sales_vat_rate_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = p.company_id AND m.category = 'VAT_RATE'
       AND m.code ~ '^[0-9]+(\.[0-9]+)?$' AND m.code::numeric = p.sales_vat_rate
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE p.sales_vat_rate IS NOT NULL;

UPDATE products p SET purchase_vat_rate_id = (
    SELECT m.id FROM master_data_items m
     WHERE m.company_id = p.company_id AND m.category = 'VAT_RATE'
       AND m.code ~ '^[0-9]+(\.[0-9]+)?$' AND m.code::numeric = p.purchase_vat_rate
     ORDER BY m.is_active DESC, m.id ASC LIMIT 1)
 WHERE p.purchase_vat_rate IS NOT NULL;
