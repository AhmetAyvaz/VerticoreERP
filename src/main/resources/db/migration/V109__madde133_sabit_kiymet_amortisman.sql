-- bkz. PROGRESS madde 133 FAZ B / test_audit_results.md [TC-MIZAN-008 / TC-EKRAN-008] - Sabit
-- Kıymet (Duran Varlık) + Amortisman motoru (Eşit Tutarlı / Azalan Bakiyeler + kıst amortisman).

-- ═══ 1. TDHP - Maddi Duran Varlıklar branşı (bu şirkette sınıf 2 hiç yoktu) ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, 'AKTIF', x.lvl, x.nb, 'DURAN_VARLIK', true, x.selectable
FROM companies c
CROSS JOIN (VALUES
    ('2',      'DURAN VARLIKLAR',                NULL,  'GRUP',      'DEBIT',  false),
    ('25',     'MADDI DURAN VARLIKLAR',          '2',   'SINIF',     'DEBIT',  false),
    ('252',    'BINALAR',                        '25',  'ANA_HESAP', 'DEBIT',  false),
    ('252.01', 'BINALAR',                        '252', 'ALT_HESAP', 'DEBIT',  true),
    ('253',    'TESIS, MAKINE VE CIHAZLAR',      '25',  'ANA_HESAP', 'DEBIT',  false),
    ('253.01', 'TESIS, MAKINE VE CIHAZLAR',      '253', 'ALT_HESAP', 'DEBIT',  true),
    ('254',    'TASITLAR',                       '25',  'ANA_HESAP', 'DEBIT',  false),
    ('254.01', 'TASITLAR',                       '254', 'ALT_HESAP', 'DEBIT',  true),
    ('255',    'DEMIRBASLAR',                    '25',  'ANA_HESAP', 'DEBIT',  false),
    ('255.01', 'DEMIRBASLAR',                    '255', 'ALT_HESAP', 'DEBIT',  true),
    ('257',    'BIRIKMIS AMORTISMANLAR (-)',     '25',  'ANA_HESAP', 'CREDIT', false),
    ('257.01', 'BIRIKMIS AMORTISMANLAR (-)',     '257', 'ALT_HESAP', 'CREDIT', true)
) AS x(code, name, parent, lvl, nb, selectable)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- Amortisman gideri hesabı (Genel Yönetim - amortisman payları)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, '770.20', 'AMORTISMAN VE TUKENME PAYLARI', '770', 'GIDER', 'ALT_HESAP', 'DEBIT', true, true
FROM companies c
WHERE EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code='770')
  AND NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code='770.20');

-- ═══ 2. DURAN VARLIK KARTI ═══
CREATE TABLE IF NOT EXISTS fixed_assets (
    id                     BIGSERIAL PRIMARY KEY,
    company_id             BIGINT       NOT NULL,
    asset_code             VARCHAR(30)  NOT NULL,
    name                   VARCHAR(200) NOT NULL,
    category               VARCHAR(50),
    acquisition_date       DATE         NOT NULL,
    acquisition_cost       NUMERIC(18,2) NOT NULL,
    salvage_value          NUMERIC(18,2) NOT NULL DEFAULT 0,
    useful_life_years      INT          NOT NULL,
    method                 VARCHAR(20)  NOT NULL DEFAULT 'STRAIGHT_LINE',  -- STRAIGHT_LINE | DECLINING_BALANCE
    declining_rate         NUMERIC(6,3),               -- azalan bakiyeler yıllık oran % (boşsa 2 × normal oran)
    pro_rata_first_year    BOOLEAN      NOT NULL DEFAULT FALSE,  -- kıst amortisman (binek oto vb.)
    asset_account          VARCHAR(20)  NOT NULL DEFAULT '255.01',
    accum_depr_account     VARCHAR(20)  NOT NULL DEFAULT '257.01',
    expense_account        VARCHAR(20)  NOT NULL DEFAULT '770.20',
    accumulated_depreciation NUMERIC(18,2) NOT NULL DEFAULT 0,
    status                 VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | FULLY_DEPRECIATED | DISPOSED
    disposal_date          DATE,
    created_at             TIMESTAMP    NOT NULL DEFAULT now(),
    created_by             BIGINT
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_fixed_assets_code ON fixed_assets (company_id, asset_code);

-- ═══ 3. AMORTİSMAN TABLOSU (aylık plan) ═══
CREATE TABLE IF NOT EXISTS depreciation_schedule (
    id                   BIGSERIAL PRIMARY KEY,
    company_id           BIGINT       NOT NULL,
    asset_id             BIGINT       NOT NULL REFERENCES fixed_assets(id) ON DELETE CASCADE,
    period_year          INT          NOT NULL,
    period_month         INT          NOT NULL,
    depreciation_amount  NUMERIC(18,2) NOT NULL,
    accumulated_after    NUMERIC(18,2) NOT NULL,
    book_value_after     NUMERIC(18,2) NOT NULL,
    posted               BOOLEAN      NOT NULL DEFAULT FALSE,
    journal_entry_id     BIGINT,
    UNIQUE (asset_id, period_year, period_month)
);
CREATE INDEX IF NOT EXISTS ix_depr_schedule_period ON depreciation_schedule (company_id, period_year, period_month, posted);

-- ═══ 4. AMORTİSMAN YEVMİYE KURALI ═══
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'DEPRECIATION_POSTED', NULL, 10, true, 'Donem Sonu Amortisman Fisi'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='DEPRECIATION_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'NET_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('770.20','DEBIT',1), ('257.01','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='DEPRECIATION_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);
