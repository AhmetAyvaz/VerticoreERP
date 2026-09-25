-- 2. plan: lot takipli urunlerde raf (lokasyon) bazinda lot detayi. stock_by_location (toplam) DEGISMEZ; bu tablo yalniz
-- yerlestirme/toplama akisinda tutulan lot kirilimidir (lot/SKT'ye gore raf secimi icin). Seri no takipli urunler kapsam disi.
CREATE TABLE stock_by_location_lot (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    lot_no VARCHAR(60) NOT NULL,
    expiry_date DATE,
    quantity NUMERIC(18,3) NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_stock_by_location_lot ON stock_by_location_lot (company_id, location_id, product_id, lot_no);
CREATE INDEX ix_stock_by_location_lot_product ON stock_by_location_lot (company_id, product_id);

ALTER TABLE wms_pick_lines ADD COLUMN lot_no VARCHAR(60);
ALTER TABLE wms_pick_lines ADD COLUMN expiry_date DATE;
