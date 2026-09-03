-- bkz. PROGRESS madde 132 FAZ A / test_audit_results.md [TC-MIZAN-004], [TC-DOVIZ-004] -
-- Dönem sonu kur değerleme (VUK 280) + kur farkı faturası otomasyonu.

-- ═══ 1. 646 / 656 hesaplarının TÜM şirketlerde bulunması (V32 yalnız company_id=1 için ekledi) ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, x.type, 'ALT_HESAP', x.nb, true, true
FROM companies c
CROSS JOIN (VALUES
    ('646',    'KAMBIYO KARLARI',    '64', 'GELIR', 'CREDIT'),
    ('646.01', 'KAMBIYO KARLARI',    '646','GELIR', 'CREDIT'),
    ('656',    'KAMBIYO ZARARLARI',  '65', 'GIDER', 'DEBIT'),
    ('656.01', 'KAMBIYO ZARARLARI',  '656','GIDER', 'DEBIT')
) AS x(code, name, parent, type, nb)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code=x.code)
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id=c.id AND a.account_code=x.parent);
-- account_level 'ANA_HESAP' düzeltmesi (646/656 kendileri ana hesap)
UPDATE chart_of_accounts SET account_level='ANA_HESAP', is_selectable=false
WHERE account_code IN ('646','656') AND account_level='ALT_HESAP';

-- ═══ 2. DEĞERLEME KOŞUSU + SATIRLARI ═══
CREATE TABLE IF NOT EXISTS fx_revaluation_runs (
    id                      BIGSERIAL PRIMARY KEY,
    company_id              BIGINT      NOT NULL,
    valuation_date          DATE        NOT NULL,
    status                  VARCHAR(20) NOT NULL DEFAULT 'DRAFT',  -- DRAFT | POSTED | REVERSED
    total_gain              NUMERIC(18,2) NOT NULL DEFAULT 0,
    total_loss              NUMERIC(18,2) NOT NULL DEFAULT 0,
    posted_journal_entry_id BIGINT,
    reversal_journal_entry_id BIGINT,
    note                    VARCHAR(300),
    created_at              TIMESTAMP   NOT NULL DEFAULT now(),
    created_by              BIGINT
);
CREATE INDEX IF NOT EXISTS ix_fx_reval_runs_company ON fx_revaluation_runs (company_id, valuation_date);

CREATE TABLE IF NOT EXISTS fx_revaluation_lines (
    id              BIGSERIAL PRIMARY KEY,
    run_id          BIGINT      NOT NULL REFERENCES fx_revaluation_runs(id) ON DELETE CASCADE,
    scope           VARCHAR(15) NOT NULL,          -- AR | AP | CASH_BANK
    reference_id    BIGINT,
    reference_label VARCHAR(200),
    party_account   VARCHAR(20) NOT NULL,
    currency        VARCHAR(3)  NOT NULL,
    foreign_amount  NUMERIC(18,2) NOT NULL,
    booked_rate     NUMERIC(18,6) NOT NULL,
    valuation_rate  NUMERIC(18,6) NOT NULL,
    booked_try      NUMERIC(18,2) NOT NULL,
    valuation_try   NUMERIC(18,2) NOT NULL,
    difference      NUMERIC(18,2) NOT NULL,        -- +: kâr (646), -: zarar (656)
    is_gain         BOOLEAN     NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_fx_reval_lines_run ON fx_revaluation_lines (run_id);

-- ═══ 3. POSTING RULE - FX_REVALUATION_POSTED (satır bazında; {PARTY_ACCOUNT} + fx_result) ═══
-- Kazanç: [party hesabı] BORÇ / 646.01 ALACAK   (AR'de alacak artışı, AP'de borç azalışı)
-- Zarar:  656.01 BORÇ / [party hesabı] ALACAK
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'FX_REVALUATION_POSTED', '{"all":[{"field":"fx_result","operator":"EQUALS","value":"GAIN"}]}', 10, true, 'Kur Degerleme - Kambiyo Kari'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='FX_REVALUATION_POSTED'
                  AND r.condition_json::text LIKE '%GAIN%');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'GRAND_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('{PARTY_ACCOUNT}','DEBIT',1), ('646.01','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='FX_REVALUATION_POSTED' AND r.condition_json::text LIKE '%GAIN%'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'FX_REVALUATION_POSTED', '{"all":[{"field":"fx_result","operator":"EQUALS","value":"LOSS"}]}', 11, true, 'Kur Degerleme - Kambiyo Zarari'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='FX_REVALUATION_POSTED'
                  AND r.condition_json::text LIKE '%LOSS%');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'GRAND_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('656.01','DEBIT',1), ('{PARTY_ACCOUNT}','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='FX_REVALUATION_POSTED' AND r.condition_json::text LIKE '%LOSS%'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- ═══ 4. KUR FARKI FATURASI PARAMETRESİ ═══
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'FX_DIFF_INVOICE_ENABLED', 'BOOLEAN', 'true',
       'Dövizli fatura farklı kurla kapandığında KDV''li kur farkı faturası otomatik önerilsin mi (KDV GUT III/A-5.3).',
       true, 'Kur Farkı Faturası Otomasyonu', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='FX_DIFF_INVOICE_ENABLED');
