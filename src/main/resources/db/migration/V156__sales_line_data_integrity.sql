-- bkz. PROGRESS madde 155 FAZ 4 (MASTER ERP FORM & DATA INTEGRITY SPEC) — Teklif→Sipariş→
-- İrsaliye→Fatura dönüşümünde SIFIR VERİ KAYBI: kalem tablosu ortak alanlar (3 kademe iskonto,
-- lot/seri/SKT, satır notu, fiyat kaynağı) tüm satış zinciri kalemlerinde bulunur.

-- ── Teklif kalemi ──
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS discount3 NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS lot_no VARCHAR(60);
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS serial_no VARCHAR(80);
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS expiry_date DATE;
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS line_note VARCHAR(500);
ALTER TABLE sales_offer_items ADD COLUMN IF NOT EXISTS price_source VARCHAR(30);

-- ── Sipariş kalemi ──
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS discount3 NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS lot_no VARCHAR(60);
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS serial_no VARCHAR(80);
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS expiry_date DATE;
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS line_note VARCHAR(500);
ALTER TABLE sales_order_items ADD COLUMN IF NOT EXISTS price_source VARCHAR(30);

-- ── İrsaliye kalemi (lot/seri/SKT + notes ZATEN var) ──
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS discount1 NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS discount2 NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS discount3 NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS vat_rate NUMERIC(5,2);
ALTER TABLE delivery_note_items ADD COLUMN IF NOT EXISTS price_source VARCHAR(30);

-- ── Fatura kalemi (disc1-4 + lot/seri/SKT + price_source_type ZATEN var) ──
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS line_note VARCHAR(500);
