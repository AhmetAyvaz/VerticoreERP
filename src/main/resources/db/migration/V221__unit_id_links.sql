-- =====================================================================
-- Birim Tanimlama - Asama 2: urun/birim baglantisi `unit_id` (FK -> units.id) ile kurulur.
-- Metin kolonlari (products.unit, products.secondary_unit, product_units.unit_code) KALIR:
-- artik degismeyen, kullaniciya gosterilmeyen teknik anahtardir (units.code) ve backend
-- her yazimda unit_id ile birlikte esler. Belge satirlari (fatura/irsaliye/teklif/siparis...)
-- unit_code'u kendi kaydi olarak saklamaya devam eder (unit_code degismedigi icin sabit kalir).
-- Katalogda karsiligi olmayan eski yazimlar icin unit_id NULL kalir (kayit bozulmaz).
-- =====================================================================

ALTER TABLE products ADD COLUMN unit_id BIGINT REFERENCES units(id);
ALTER TABLE products ADD COLUMN secondary_unit_id BIGINT REFERENCES units(id);
ALTER TABLE product_units ADD COLUMN unit_id BIGINT REFERENCES units(id);

UPDATE products p SET unit_id = u.id
FROM units u
WHERE u.company_id = p.company_id AND upper(u.code) = upper(p.unit);

UPDATE products p SET secondary_unit_id = u.id
FROM units u
WHERE u.company_id = p.company_id AND upper(u.code) = upper(p.secondary_unit);

UPDATE product_units pu SET unit_id = u.id
FROM units u
WHERE u.company_id = pu.company_id AND upper(u.code) = upper(pu.unit_code);

CREATE INDEX ix_products_unit_id ON products (unit_id);
CREATE INDEX ix_products_secondary_unit_id ON products (secondary_unit_id);
CREATE INDEX ix_product_units_unit_id ON product_units (unit_id);
