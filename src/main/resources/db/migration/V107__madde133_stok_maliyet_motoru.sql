-- bkz. PROGRESS madde 133 FAZ B / test_audit_results.md [TC-MIZAN-009 / TC-DEPO-061 / TC-EKRAN-019]
-- Gerçek stok maliyet motoru: FIFO kuyruğu + Hareketli Ağırlıklı Ortalama. Ölü
-- INV_VALUATION_METHOD parametresi canlandırıldı (FIFO | WEIGHTED_AVERAGE | LAST_PURCHASE_PRICE).

-- ═══ 1. PRODUCT - maliyet snapshot alanları ═══
ALTER TABLE products ADD COLUMN IF NOT EXISTS moving_avg_cost NUMERIC(18,4) NOT NULL DEFAULT 0;
ALTER TABLE products ADD COLUMN IF NOT EXISTS last_cost       NUMERIC(18,4) NOT NULL DEFAULT 0;
-- Başlangıç: mevcut "son alış fiyatı" modelinin değeri
UPDATE products SET moving_avg_cost = COALESCE(purchase_price, 0), last_cost = COALESCE(purchase_price, 0)
WHERE moving_avg_cost = 0;

-- ═══ 2. STOCK_MOVEMENTS - hareket anı maliyet snapshot'ı ═══
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS running_avg_cost NUMERIC(18,4);

-- ═══ 3. FIFO KUYRUK KATMANLARI ═══
CREATE TABLE IF NOT EXISTS stock_cost_layers (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT       NOT NULL,
    product_id         BIGINT       NOT NULL,
    warehouse_id       BIGINT,
    source_movement_id BIGINT,
    layer_date         TIMESTAMP    NOT NULL DEFAULT now(),
    qty_initial        NUMERIC(18,3) NOT NULL,
    qty_remaining      NUMERIC(18,3) NOT NULL,
    unit_cost          NUMERIC(18,4) NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_stock_cost_layers_fefo
    ON stock_cost_layers (company_id, product_id, layer_date, id) WHERE qty_remaining > 0;

-- ═══ 4. SMM (Satılan Malın Maliyeti) YEVMİYE KURALI ═══
-- Satış onayında ana gelir fişinden AYRI bir fiş: 621.01 (STMM) BORÇ / 153.01 (Ticari Mallar) ALACAK.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, x.type, 'ALT_HESAP', x.nb, true, true
FROM companies c
CROSS JOIN (VALUES
    ('621',    'SATILAN TICARI MALLAR MALIYETI', '62', 'GIDER', 'DEBIT'),
    ('621.01', 'SATILAN TICARI MALLAR MALIYETI', '621','GIDER', 'DEBIT'),
    ('153',    'TICARI MALLAR',                  '15', 'AKTIF', 'DEBIT'),
    ('153.01', 'TICARI MALLAR',                  '153','AKTIF', 'DEBIT')
) AS x(code, name, parent, type, nb)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code=x.code)
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code=x.parent);
UPDATE chart_of_accounts SET account_level='ANA_HESAP', is_selectable=false
WHERE account_code IN ('621','153') AND account_level='ALT_HESAP';

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'COGS_POSTED', NULL, 10, true, 'Satilan Malin Maliyeti (SMM/STMM)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='COGS_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'COST_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('621.01','DEBIT',1), ('153.01','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='COGS_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- INV_VALUATION_METHOD parametresi zaten var (enum FIFO/WEIGHTED_AVERAGE/LAST_PURCHASE_PRICE);
-- artık StockCostService tarafından okunuyor.
