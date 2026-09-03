-- bkz. PROGRESS madde 133 FAZ B / test_audit_results.md [TC-BIRIM-001/036] - Çok seviyeli birim
-- dönüşümü (ADET→KOLİ→PALET). Tek secondary_unit yerine ürün başına N alternatif birim.

CREATE TABLE IF NOT EXISTS product_units (
    id                    BIGSERIAL PRIMARY KEY,
    company_id            BIGINT       NOT NULL,
    product_id            BIGINT       NOT NULL,
    unit_code             VARCHAR(20)  NOT NULL,
    -- 1 unit_code = base_multiplier × (ürünün ana birimi)
    base_multiplier       NUMERIC(18,6) NOT NULL DEFAULT 1,
    is_stock_unit         BOOLEAN      NOT NULL DEFAULT FALSE,  -- stok/sayım varsayılan birimi
    is_default_sales_unit BOOLEAN      NOT NULL DEFAULT FALSE,
    is_purchase_unit      BOOLEAN      NOT NULL DEFAULT FALSE,
    barcode               VARCHAR(64),
    sort_order            INT          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_product_units_code ON product_units (company_id, product_id, unit_code);
CREATE INDEX IF NOT EXISTS ix_product_units_product ON product_units (company_id, product_id);

-- Mevcut ürünlerin ana birimi + (varsa) ikincil birimi product_units'e taşınır (geri uyum).
INSERT INTO product_units (company_id, product_id, unit_code, base_multiplier, is_stock_unit, is_default_sales_unit, is_purchase_unit, sort_order)
SELECT p.company_id, p.id, UPPER(TRIM(p.unit)), 1, true, true, true, 0
FROM products p
WHERE p.unit IS NOT NULL AND TRIM(p.unit) <> ''
  AND NOT EXISTS (SELECT 1 FROM product_units u WHERE u.company_id=p.company_id AND u.product_id=p.id AND u.unit_code=UPPER(TRIM(p.unit)));

INSERT INTO product_units (company_id, product_id, unit_code, base_multiplier, sort_order)
SELECT p.company_id, p.id, UPPER(TRIM(p.secondary_unit)), COALESCE(p.secondary_unit_multiplier, 1), 10
FROM products p
WHERE p.secondary_unit IS NOT NULL AND TRIM(p.secondary_unit) <> ''
  AND COALESCE(p.secondary_unit_multiplier, 0) > 0
  AND UPPER(TRIM(p.secondary_unit)) <> UPPER(TRIM(COALESCE(p.unit, '')))
  AND NOT EXISTS (SELECT 1 FROM product_units u WHERE u.company_id=p.company_id AND u.product_id=p.id AND u.unit_code=UPPER(TRIM(p.secondary_unit)));

-- Belge kalemlerinde seçilen birim kodu (unitMultiplier snapshot'ı KORUNUR - tüm miktar
-- matematiği hâlâ o katsayı üzerinden; unit_code yalnızca görünüm + yeniden çözümleme içindir).
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS unit_code VARCHAR(20);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS unit_code VARCHAR(20);
ALTER TABLE delivery_note_items    ADD COLUMN IF NOT EXISTS unit_code VARCHAR(20);

-- Ölü COSTING_METHOD / INV_VALUATION_METHOD parametresi FAZ B item 1'de (V107) canlandırılıyor;
-- burada yalnızca birim altyapısı kuruldu.
