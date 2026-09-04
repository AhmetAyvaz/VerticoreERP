-- bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine).
-- Dağınık Fire/Zayi + Konsinye + Depo Transfer + Sayım Farkı + Stok Açılış/Manuel Düzeltme
-- akışları TEK stock_vouchers / stock_voucher_items modeline konsolide edilir.
-- Yaşam döngüsü: DRAFT (stok/muhasebe/irsaliye etkisi YOK) → APPROVED (atomik: stok + yevmiye
-- + otomatik irsaliye) → CANCELLED (ters stok + ters yevmiye).

CREATE TABLE IF NOT EXISTS stock_vouchers (
    id                        BIGSERIAL PRIMARY KEY,
    company_id                BIGINT       NOT NULL,
    voucher_no                VARCHAR(50)  NOT NULL,
    -- CONSIGNMENT | SCRAP | TRANSFER | COUNT_DIFF | OPENING
    voucher_type              VARCHAR(20)  NOT NULL,
    voucher_date              DATE         NOT NULL DEFAULT CURRENT_DATE,
    -- DRAFT | APPROVED | CANCELLED
    status                    VARCHAR(15)  NOT NULL DEFAULT 'DRAFT',
    -- IN | OUT (konsinye + açılış/manuel düzeltme yönü)
    direction                 VARCHAR(5),
    -- SCRAP / COUNT_DIFF / OPENING / CONSIGNMENT için tek depo
    warehouse_id              BIGINT,
    -- TRANSFER için çift depo
    source_warehouse_id       BIGINT,
    target_warehouse_id       BIGINT,
    -- CONSIGNMENT için ilişkili cari
    party_type                VARCHAR(10),
    party_id                  BIGINT,
    -- SCRAP hareket nedeni: FIRE | BOZULMA | SKT_GECTI | CALINTI_KAYIP | RESMI_IMHA | SAYIM_EKSIGI
    reason_code               VARCHAR(20),
    reference_no              VARCHAR(60),
    -- SCRAP: KDV Kanunu 30/c indirilen KDV düzeltmesi
    vat_adjustment            BOOLEAN      NOT NULL DEFAULT FALSE,
    -- COUNT_DIFF: kaynak sayım fişi (salt-okunur referans)
    inventory_count_id        BIGINT,
    notes                     VARCHAR(500),
    total_cost                NUMERIC(18,2) NOT NULL DEFAULT 0,
    total_vat_adjustment      NUMERIC(18,2) NOT NULL DEFAULT 0,
    -- APPROVE sonrası doğan belgeler
    journal_entry_id          BIGINT,
    reversal_journal_entry_id BIGINT,
    delivery_note_id          BIGINT,
    approved_at               TIMESTAMP,
    approved_by               BIGINT,
    cancelled_at              TIMESTAMP,
    cancelled_by              BIGINT,
    created_at                TIMESTAMP    NOT NULL DEFAULT now(),
    created_by                BIGINT,
    UNIQUE (company_id, voucher_no)
);
CREATE INDEX IF NOT EXISTS ix_stock_vouchers_company ON stock_vouchers (company_id, status, voucher_type, voucher_date);
CREATE INDEX IF NOT EXISTS ix_stock_vouchers_count ON stock_vouchers (inventory_count_id);

CREATE TABLE IF NOT EXISTS stock_voucher_items (
    id          BIGSERIAL PRIMARY KEY,
    voucher_id  BIGINT       NOT NULL REFERENCES stock_vouchers(id) ON DELETE CASCADE,
    product_id  BIGINT       NOT NULL,
    quantity    NUMERIC(18,3) NOT NULL,
    -- APPROVE anında güncel WACC birim maliyeti mühürlenir (snapshot)
    unit_cost   NUMERIC(18,2) NOT NULL DEFAULT 0,
    -- SCRAP 30/c için ürünün varsayılan alış KDV oranı
    vat_rate    NUMERIC(5,2)  NOT NULL DEFAULT 0,
    lot_no      VARCHAR(60),
    expiry_date DATE,
    line_note   VARCHAR(300)
);
CREATE INDEX IF NOT EXISTS ix_stock_voucher_items_voucher ON stock_voucher_items (voucher_id);

-- ═══ YEVMİYE OTOMASYONU KURALLARI (Hesap Bağlantı / Mapping Engine) ═══
-- Hesap kodları koda GÖMÜLMEZ: /accounting/posting-rules (Yevmiye Otomasyonu) üzerinden yönetilir.
-- COST_TOTAL = kalemlerin (miktar × mühürlenen birim maliyet) toplamı.
-- VAT_TOTAL  = SCRAP 30/c indirilen KDV düzeltmesi toplamı.

-- SCRAP / COUNT_DIFF eksiği / OPENING(OUT): 689.05 BORÇ (fire/zayi gideri) / 153.01 ALACAK (stok);
-- 30/c → ek 689.05 BORÇ / 391.20 ALACAK.
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'STOCK_VOUCHER_SCRAP_APPROVED', NULL, 10, true, 'Stok Fişi - Fire/Zayi/Sayım Eksiği'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='STOCK_VOUCHER_SCRAP_APPROVED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('689.05', 'DEBIT',  'COST_TOTAL', 1),
    ('153.01', 'CREDIT', 'COST_TOTAL', 2),
    ('689.05', 'DEBIT',  'VAT_TOTAL',  3),
    ('391.20', 'CREDIT', 'VAT_TOTAL',  4)
) AS x(acc, side, basis, ord)
WHERE r.event_type='STOCK_VOUCHER_SCRAP_APPROVED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'STOCK_VOUCHER_SCRAP_CANCELLED', NULL, 10, true, 'Stok Fişi - Fire/Zayi İptal (ters kayıt)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='STOCK_VOUCHER_SCRAP_CANCELLED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('153.01', 'DEBIT',  'COST_TOTAL', 1),
    ('689.05', 'CREDIT', 'COST_TOTAL', 2),
    ('391.20', 'DEBIT',  'VAT_TOTAL',  3),
    ('689.05', 'CREDIT', 'VAT_TOTAL',  4)
) AS x(acc, side, basis, ord)
WHERE r.event_type='STOCK_VOUCHER_SCRAP_CANCELLED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- COUNT_DIFF fazlası / OPENING(IN) manuel giriş: 153.01 BORÇ (stok) / 679.02 ALACAK (olağandışı gelir/kar).
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'STOCK_VOUCHER_SURPLUS_APPROVED', NULL, 10, true, 'Stok Fişi - Sayım Fazlası / Manuel Giriş'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='STOCK_VOUCHER_SURPLUS_APPROVED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('153.01', 'DEBIT',  'COST_TOTAL', 1),
    ('679.02', 'CREDIT', 'COST_TOTAL', 2)
) AS x(acc, side, basis, ord)
WHERE r.event_type='STOCK_VOUCHER_SURPLUS_APPROVED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'STOCK_VOUCHER_SURPLUS_CANCELLED', NULL, 10, true, 'Stok Fişi - Sayım Fazlası İptal (ters kayıt)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='STOCK_VOUCHER_SURPLUS_CANCELLED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('679.02', 'DEBIT',  'COST_TOTAL', 1),
    ('153.01', 'CREDIT', 'COST_TOTAL', 2)
) AS x(acc, side, basis, ord)
WHERE r.event_type='STOCK_VOUCHER_SURPLUS_CANCELLED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- OPENING (stok açılış, IN): 153.01 BORÇ / 500.01 ALACAK (sermaye / açılış).
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'STOCK_VOUCHER_OPENING_APPROVED', NULL, 10, true, 'Stok Fişi - Stok Açılış'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='STOCK_VOUCHER_OPENING_APPROVED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('153.01', 'DEBIT',  'COST_TOTAL', 1),
    ('500.01', 'CREDIT', 'COST_TOTAL', 2)
) AS x(acc, side, basis, ord)
WHERE r.event_type='STOCK_VOUCHER_OPENING_APPROVED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'STOCK_VOUCHER_OPENING_CANCELLED', NULL, 10, true, 'Stok Fişi - Stok Açılış İptal (ters kayıt)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='STOCK_VOUCHER_OPENING_CANCELLED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('500.01', 'DEBIT',  'COST_TOTAL', 1),
    ('153.01', 'CREDIT', 'COST_TOTAL', 2)
) AS x(acc, side, basis, ord)
WHERE r.event_type='STOCK_VOUCHER_OPENING_CANCELLED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- 500 / 500.01 / 679.02 / 689.05 hesaplarının varlığını garanti et (TDHP sparse; V60/V107
-- yalnızca company 1 için 679.02/689.02 eklemişti, 5xx sermaye grubu hiç yok).
-- Önce ANA_HESAP 500 (parent yoksa), sonra alt hesaplar - hepsi idempotent NOT EXISTS ile.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable, is_active)
SELECT c.id, '500', 'SERMAYE', '50', 'PASIF', 'ANA_HESAP', 'CREDIT', false, true
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts x WHERE x.company_id=c.id AND x.account_code='500');

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable, is_active)
SELECT c.id, v.code, v.name, v.parent, v.atype, 'ALT_HESAP', v.nb, true, true
FROM companies c CROSS JOIN (VALUES
    ('500.01', 'SERMAYE (STOK AÇILIŞ)', '500', 'PASIF', 'CREDIT'),
    ('679.02', 'STOK SAYIM FAZLASI GELİRİ', '679', 'GELIR', 'CREDIT'),
    ('689.05', 'FİRE / ZAYİ / İMHA GİDERİ', '689', 'GIDER', 'DEBIT')
) AS v(code, name, parent, atype, nb)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts x WHERE x.company_id=c.id AND x.account_code=v.code);
