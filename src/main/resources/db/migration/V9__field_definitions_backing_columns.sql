-- =====================================================================
-- field_definitions'a V8'de tasinan bazi alanlarin (Plasiyer Kodu,
-- Tasiyici Firma, Surucu Adi, Arac Plakasi, Raf/Lokasyon Kodu) veriyi
-- fiilen saklayacagi bir DB kolonu yoktu (field_definitions yalnizca
-- BIR alanin davranis kuralini/metadata'sini tutar, gercek veriyi
-- degil). Bu migration o eksik kolonlari ekler; iskonto_1/iskonto_2/
-- tevkifat (invoice_items.discount_1/discount_2/withholding_rate) ve
-- iban (suppliers.iban) icin zaten kolon vardi, burada tekrar eklenmez.
-- =====================================================================
ALTER TABLE customers ADD COLUMN salesman_code VARCHAR(50);
ALTER TABLE products ADD COLUMN shelf_location_code VARCHAR(50);
ALTER TABLE invoices ADD COLUMN carrier_company VARCHAR(255);
ALTER TABLE invoices ADD COLUMN driver_name VARCHAR(255);
ALTER TABLE invoices ADD COLUMN vehicle_plate VARCHAR(20);
