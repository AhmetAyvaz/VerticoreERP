-- bkz. PROGRESS madde 134 FAZ C / test_audit_results.md [TC-BIRIM-003] - Değişken tartılı ürün
-- (Catch-weight) + depo-bazlı (per-warehouse) stok maliyetleme.

-- ═══ 1. CATCH-WEIGHT ═══
ALTER TABLE products ADD COLUMN IF NOT EXISTS is_catch_weight BOOLEAN NOT NULL DEFAULT FALSE;
-- 1 adet nominal ağırlık ve tolerans (%); fiili tartım bu aralık dışındaysa uyarı.
ALTER TABLE products ADD COLUMN IF NOT EXISTS nominal_weight  NUMERIC(18,3);
ALTER TABLE products ADD COLUMN IF NOT EXISTS weight_tolerance_pct NUMERIC(5,2) NOT NULL DEFAULT 0;

-- Belge kaleminde: quantity = adet sayısı, catch_weight = fiili toplam ağırlık (stok + fiyat bundan).
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS catch_weight NUMERIC(18,3);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS catch_weight NUMERIC(18,3);
ALTER TABLE delivery_note_items    ADD COLUMN IF NOT EXISTS catch_weight NUMERIC(18,3);

-- ═══ 2. PER-WAREHOUSE MALİYET ═══
ALTER TABLE warehouse_stock ADD COLUMN IF NOT EXISTS moving_avg_cost NUMERIC(18,4) NOT NULL DEFAULT 0;
ALTER TABLE warehouse_stock ADD COLUMN IF NOT EXISTS last_cost       NUMERIC(18,4) NOT NULL DEFAULT 0;
-- başlangıç: ürünün mevcut şirket-geneli hareketli ortalaması
UPDATE warehouse_stock ws SET moving_avg_cost = p.moving_avg_cost, last_cost = p.last_cost
FROM products p WHERE p.id = ws.product_id AND ws.moving_avg_cost = 0;

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'INVENTORY', 'INV_COST_PER_WAREHOUSE', 'BOOLEAN', 'false',
       'Stok maliyeti depo bazında mı izlensin (açık = her deponun kendi hareketli ortalaması / FIFO kuyruğu; kapalı = şirket geneli).',
       true, 'Depo Bazlı Stok Maliyeti', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='INV_COST_PER_WAREHOUSE');
