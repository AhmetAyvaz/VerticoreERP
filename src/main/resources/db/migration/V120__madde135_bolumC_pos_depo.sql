-- bkz. PROGRESS madde 135 BÖLÜM C - Perakende (POS) / Saha / Depo & Lojistik kalan bulguları.

-- ═══ TC-POS-002 : Ağırlıklı Barkod (Embedded Weight/Price) ═══
CREATE TABLE IF NOT EXISTS barcode_prefix_rules (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    prefix         VARCHAR(4)   NOT NULL,        -- 28 / 29 / 20 ...
    format         VARCHAR(20)  NOT NULL,        -- EMBEDDED_WEIGHT | EMBEDDED_PRICE
    product_code_start INT      NOT NULL DEFAULT 1,   -- ürün kodu başlangıç (0-index sonrası hane)
    product_code_len   INT      NOT NULL DEFAULT 6,
    value_start        INT      NOT NULL DEFAULT 7,   -- ağırlık/fiyat hane başlangıcı
    value_len          INT      NOT NULL DEFAULT 5,
    value_decimals     INT      NOT NULL DEFAULT 3,   -- ağırlıkta 3 (kg), fiyatta 2
    is_active      BOOLEAN      NOT NULL DEFAULT true,
    UNIQUE (company_id, prefix)
);
INSERT INTO barcode_prefix_rules (company_id, prefix, format, product_code_start, product_code_len, value_start, value_len, value_decimals)
SELECT c.id, '28', 'EMBEDDED_WEIGHT', 2, 5, 7, 5, 3 FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM barcode_prefix_rules r WHERE r.company_id=c.id AND r.prefix='28');
INSERT INTO barcode_prefix_rules (company_id, prefix, format, product_code_start, product_code_len, value_start, value_len, value_decimals)
SELECT c.id, '29', 'EMBEDDED_PRICE', 2, 5, 7, 5, 2 FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM barcode_prefix_rules r WHERE r.company_id=c.id AND r.prefix='29');

-- ═══ TC-POS-008 : Vardiya / Z Raporu / Kasa Devri ═══
CREATE TABLE IF NOT EXISTS pos_shifts (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT       NOT NULL,
    warehouse_id       BIGINT,
    cashier_user_id    BIGINT       NOT NULL,
    opened_at          TIMESTAMP    NOT NULL DEFAULT now(),
    opening_float      NUMERIC(18,2) NOT NULL DEFAULT 0,
    closed_at          TIMESTAMP,
    expected_cash      NUMERIC(18,2),
    counted_cash       NUMERIC(18,2),
    card_total         NUMERIC(18,2) NOT NULL DEFAULT 0,
    check_total        NUMERIC(18,2) NOT NULL DEFAULT 0,
    refund_total       NUMERIC(18,2) NOT NULL DEFAULT 0,
    difference         NUMERIC(18,2),
    difference_owner   VARCHAR(20),               -- KASIYER | SIRKET
    carried_to_next    NUMERIC(18,2) NOT NULL DEFAULT 0,
    status             VARCHAR(15)  NOT NULL DEFAULT 'OPEN',  -- OPEN | CLOSED
    notes              VARCHAR(400),
    created_at         TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_pos_shifts_company ON pos_shifts (company_id, status);

-- ═══ TC-POS-009 : ÖKC / Yeni Nesil Yazarkasa (bilgi fişi içe aktarma) ═══
CREATE TABLE IF NOT EXISTS okc_devices (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    device_serial  VARCHAR(40)  NOT NULL,
    device_label   VARCHAR(120),
    warehouse_id   BIGINT,
    is_active      BOOLEAN      NOT NULL DEFAULT true,
    UNIQUE (company_id, device_serial)
);
CREATE TABLE IF NOT EXISTS okc_z_reports (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    device_serial  VARCHAR(40)  NOT NULL,
    z_no           INT          NOT NULL,
    report_date    DATE         NOT NULL,
    gross_sales    NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total      NUMERIC(18,2) NOT NULL DEFAULT 0,
    cash_total     NUMERIC(18,2) NOT NULL DEFAULT 0,
    card_total     NUMERIC(18,2) NOT NULL DEFAULT 0,
    matched_pos_amount NUMERIC(18,2),
    reconciled     BOOLEAN      NOT NULL DEFAULT false,
    imported_at    TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (company_id, device_serial, z_no)
);

-- ═══ TC-SEVK-001 : e-İrsaliye eksik alanları ═══
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS driver2_name   VARCHAR(120);
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS driver2_tckn   VARCHAR(11);
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS trailer_plate  VARCHAR(20);
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS package_count  INT;
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS package_type   VARCHAR(30);   -- KOLI | PALET | CUVAL | KAFES ...
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS transport_mode VARCHAR(20);   -- KENDI_ARACI | NAKLIYECI | KARGO
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS departure_time TIMESTAMP;
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS receiver_name  VARCHAR(120);
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS receiver_tckn  VARCHAR(11);

-- ═══ TC-DEPO-004 : Depo Bazlı Eksi Stok Politikası ═══
ALTER TABLE warehouses ADD COLUMN IF NOT EXISTS allow_negative_stock VARCHAR(20);  -- NULL=şirket / ALLOW / WARN_AND_ALLOW / BLOCK

-- ═══ TC-DEPO-005 : Adresli Depo (Koridor-Raf-Göz) ═══
CREATE TABLE IF NOT EXISTS warehouse_locations (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    warehouse_id   BIGINT       NOT NULL,
    code           VARCHAR(40)  NOT NULL,        -- A-01-03-2 (bölge-koridor-raf-göz)
    parent_id      BIGINT,
    location_type  VARCHAR(15)  NOT NULL DEFAULT 'BIN',  -- ZONE | AISLE | RACK | BIN
    is_pickable    BOOLEAN      NOT NULL DEFAULT true,
    is_active      BOOLEAN      NOT NULL DEFAULT true,
    UNIQUE (company_id, warehouse_id, code)
);
CREATE TABLE IF NOT EXISTS stock_by_location (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    location_id    BIGINT       NOT NULL,
    product_id     BIGINT       NOT NULL,
    quantity       NUMERIC(18,3) NOT NULL DEFAULT 0,
    updated_at     TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (company_id, location_id, product_id)
);

-- ═══ TC-DEPO-009 : Fire / Zayi / İmha Fişi + KDV 30/c ═══
CREATE TABLE IF NOT EXISTS stock_scrap_documents (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    document_no    VARCHAR(50)  NOT NULL,
    document_date  DATE         NOT NULL,
    warehouse_id   BIGINT,
    reason_code    VARCHAR(30)  NOT NULL,        -- FIRE | CALINTI | BOZULMA | IMHA | SKT_GECTI
    reference_doc  VARCHAR(120),                  -- takdir komisyonu / imha tutanağı no
    vat_adjustment BOOLEAN      NOT NULL DEFAULT true,  -- KDV 30/c: indirilen KDV düzeltilsin mi (belgeli zayi hariç)
    total_cost     NUMERIC(18,2) NOT NULL DEFAULT 0,
    total_vat_adjustment NUMERIC(18,2) NOT NULL DEFAULT 0,
    journal_entry_id BIGINT,
    reversal_entry_id BIGINT,
    status         VARCHAR(15)  NOT NULL DEFAULT 'POSTED',
    notes          VARCHAR(400),
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    created_by     BIGINT,
    UNIQUE (company_id, document_no)
);
CREATE TABLE IF NOT EXISTS stock_scrap_items (
    id             BIGSERIAL PRIMARY KEY,
    document_id    BIGINT       NOT NULL REFERENCES stock_scrap_documents(id) ON DELETE CASCADE,
    product_id     BIGINT       NOT NULL,
    quantity       NUMERIC(18,3) NOT NULL,
    unit_cost      NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_rate       NUMERIC(5,2)  NOT NULL DEFAULT 20
);

-- TDHP: 157 Diğer Stok Kayıpları (yoksa)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, 'AKTIF', x.lvl, 'DEBIT', true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('157',    'DIGER STOKLAR',        '15',  'ANA_HESAP', false),
    ('157.01', 'FIRE VE ZAYI STOKLAR', '157', 'ALT_HESAP', true)
) AS x(code, name, parent, lvl, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);
-- 689.05 Stok İmha/Zayi Gideri
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, '689.05', 'STOK FIRE / ZAYI / IMHA GIDERI', '689', 'GIDER', 'ALT_HESAP', 'DEBIT', true, true
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code='689.05');

-- ═══ TC-DEPO-011 : Set / Paket Ürün BOM ═══
CREATE TABLE IF NOT EXISTS product_kit_components (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT       NOT NULL,
    kit_product_id BIGINT       NOT NULL,
    component_product_id BIGINT NOT NULL,
    quantity       NUMERIC(18,3) NOT NULL DEFAULT 1,
    UNIQUE (company_id, kit_product_id, component_product_id)
);
ALTER TABLE products ADD COLUMN IF NOT EXISTS is_kit BOOLEAN NOT NULL DEFAULT false;

-- ═══ TC-DEPO-013 : Satın Alma Önerisi (lead time / MOQ zaten V119'da product'a eklendi) ═══
-- ek parametre yok - ReorderAlertsService hesabı lead_time_days / min_order_qty / qty_on_way / qty_reserved dahil eder.
