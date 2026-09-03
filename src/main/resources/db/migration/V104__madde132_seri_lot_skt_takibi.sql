-- bkz. PROGRESS madde 132 FAZ A / test_audit_results.md [TC-DEPO-001/002/003] - Seri No /
-- Lot-Parti / SKT takibi + FEFO çıkış. Ölü INV_TRACK_SERIAL_LOT_NUMBER parametresi canlandırıldı.

-- ═══ 1. PRODUCT - izleme tipi ═══
ALTER TABLE products ADD COLUMN IF NOT EXISTS tracking_type VARCHAR(15) NOT NULL DEFAULT 'NONE';
-- NONE | SERIAL | LOT | LOT_EXPIRY

-- ═══ 2. STOCK_LOTS - parti/seri stok kayıtları ═══
CREATE TABLE IF NOT EXISTS stock_lots (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT       NOT NULL,
    product_id         BIGINT       NOT NULL,
    warehouse_id       BIGINT,
    lot_no             VARCHAR(60),
    serial_no          VARCHAR(80),
    production_date    DATE,
    expiry_date        DATE,
    qty_on_hand        NUMERIC(18,3) NOT NULL DEFAULT 0,
    supplier_batch_ref VARCHAR(120),
    status             VARCHAR(15)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | DEPLETED | BLOCKED | RECALLED
    created_at         TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_stock_lots_identity
    ON stock_lots (company_id, product_id, COALESCE(warehouse_id, -1), COALESCE(lot_no, ''), COALESCE(serial_no, ''));
CREATE INDEX IF NOT EXISTS ix_stock_lots_product ON stock_lots (company_id, product_id, status);
CREATE INDEX IF NOT EXISTS ix_stock_lots_expiry ON stock_lots (company_id, expiry_date) WHERE expiry_date IS NOT NULL;

-- ═══ 3. STOCK_MOVEMENTS - lot bağı ═══
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS lot_id BIGINT;
CREATE INDEX IF NOT EXISTS ix_stock_movements_lot ON stock_movements (lot_id) WHERE lot_id IS NOT NULL;

-- ═══ 4. BELGE KALEMLERİ - lot/seri/SKT giriş alanları ═══
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS lot_no      VARCHAR(60);
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS serial_no   VARCHAR(80);
ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS expiry_date DATE;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS lot_no          VARCHAR(60);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS serial_no       VARCHAR(80);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS production_date DATE;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS expiry_date     DATE;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS supplier_batch_ref VARCHAR(120);
ALTER TABLE delivery_note_items    ADD COLUMN IF NOT EXISTS lot_no      VARCHAR(60);
ALTER TABLE delivery_note_items    ADD COLUMN IF NOT EXISTS serial_no   VARCHAR(80);
ALTER TABLE delivery_note_items    ADD COLUMN IF NOT EXISTS expiry_date DATE;

-- ═══ 5. PARAMETRELER ═══
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'INVENTORY', v.k, v.dt, v.val, v.descr, true, v.title, '', v.unit FROM companies c CROSS JOIN (VALUES
    ('INV_BLOCK_EXPIRED_SALE', 'BOOLEAN', 'true', 'SKT''si geçmiş parti satış/çıkış engellensin mi (gıda/ilaç sektörü için zorunlu).', 'SKT Geçmiş Parti Satışını Engelle', ''),
    ('INV_EXPIRY_WARN_DAYS',   'INTEGER', '60',   'Kaç gün kala "SKT Yaklaşan Stok" raporunda uyarı verilsin.', 'SKT Uyarı Eşiği', 'gün'),
    ('INV_FEFO_ENFORCE',       'BOOLEAN', 'true', 'Çıkış kaleminde lot seçilmezse FEFO (ilk biten ilk çıkar) otomatik uygulansın mı.', 'FEFO Otomatik Lot Seçimi', '')
) AS v(k, dt, val, descr, title, unit)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key=v.k);

-- INV_TRACK_SERIAL_LOT_NUMBER artık "master anahtar" olarak canlı (ProductController tracking_type
-- düzenlemesini bu parametreye bağlar); ölü parametre kaydı olduğu gibi korunur.
