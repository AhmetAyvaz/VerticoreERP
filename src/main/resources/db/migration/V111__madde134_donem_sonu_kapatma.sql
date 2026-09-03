-- bkz. PROGRESS madde 134 FAZ C / test_audit_results.md [TC-MIZAN-005] - Dönem sonu maliyet
-- aktarımı (7/A gider hesapları → 771 yansıtma → 632 sonuç) + VUK Mük.298 yeniden değerleme +
-- duran varlık elden çıkarma kâr/zarar (679/689).

-- ═══ 1. Eksik TDHP hesapları ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, x.type, x.lvl, x.nb, true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('63',     'FAALIYET GIDERLERI (-)',                '6',   'GIDER', 'SINIF',     'DEBIT',  false),
    ('632',    'GENEL YONETIM GIDERLERI (-)',           '63',  'GIDER', 'ANA_HESAP', 'DEBIT',  false),
    ('632.01', 'GENEL YONETIM GIDERLERI (-)',           '632', 'GIDER', 'ALT_HESAP', 'DEBIT',  true),
    ('771',    'GENEL YONETIM GIDERLERI YANSITMA (-)',  '77',  'GIDER', 'ANA_HESAP', 'CREDIT', false),
    ('771.01', 'GENEL YONETIM GIDERLERI YANSITMA (-)',  '771', 'GIDER', 'ALT_HESAP', 'CREDIT', true),
    ('67',     'DIGER FAALIYETLERDEN OLAGAN GELIR VE KARLAR', '6', 'GELIR', 'SINIF', 'CREDIT', false),
    ('679',    'DIGER OLAGANDISI GELIR VE KARLAR',      '67',  'GELIR', 'ANA_HESAP', 'CREDIT', false),
    ('679.03', 'SABIT KIYMET SATIS KARI',               '679', 'GELIR', 'ALT_HESAP', 'CREDIT', true),
    ('68',     'DIGER FAALIYETLERDEN OLAGAN GIDER VE ZARARLAR', '6', 'GIDER', 'SINIF', 'DEBIT', false),
    ('689',    'DIGER OLAGANDISI GIDER VE ZARARLAR',    '68',  'GIDER', 'ANA_HESAP', 'DEBIT',  false),
    ('689.03', 'SABIT KIYMET SATIS ZARARI',             '689', 'GIDER', 'ALT_HESAP', 'DEBIT',  true),
    ('690',    'DONEM KARI VEYA ZARARI',                '6',   'PASIF', 'ANA_HESAP', 'CREDIT', false),
    ('690.01', 'DONEM KARI VEYA ZARARI',                '690', 'PASIF', 'ALT_HESAP', 'CREDIT', true)
) AS x(code, name, parent, type, lvl, nb, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- 522 Maddi Duran Varlık Yeniden Değerleme Artışları (özkaynak - PASIF)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, 'PASIF', x.lvl, 'CREDIT', true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('5',      'KAYNAKLAR (PASIF)',                       NULL,  'GRUP',      false),
    ('52',     'SERMAYE YEDEKLERI',                       '5',   'SINIF',     false),
    ('522',    'MDV YENIDEN DEGERLEME ARTISLARI',         '52',  'ANA_HESAP', false),
    ('522.01', 'MDV YENIDEN DEGERLEME ARTISLARI',         '522', 'ALT_HESAP', true)
) AS x(code, name, parent, lvl, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- ═══ 2. DÖNEM SONU KAPANIŞ KOŞULARI ═══
CREATE TABLE IF NOT EXISTS period_end_closings (
    id                BIGSERIAL PRIMARY KEY,
    company_id        BIGINT       NOT NULL,
    period_year       INT          NOT NULL,
    period_month      INT          NOT NULL,
    kind              VARCHAR(20)  NOT NULL,   -- REFLECTION | RESULT_TRANSFER
    status            VARCHAR(15)  NOT NULL DEFAULT 'POSTED',  -- POSTED | REVERSED
    journal_entry_id  BIGINT,
    reversal_entry_id BIGINT,
    total_amount      NUMERIC(18,2) NOT NULL DEFAULT 0,
    created_at        TIMESTAMP    NOT NULL DEFAULT now(),
    created_by        BIGINT,
    UNIQUE (company_id, period_year, period_month, kind, status)
);

-- ═══ 3. POSTING RULES ═══
-- 7/A yansıtma: {SOURCE_ACCOUNT} = ilgili 77x gider hesabı; 632.01 borç / {SOURCE_ACCOUNT} alacak
-- (771 yansıtma satırı da eklenir - servis tarafından, çünkü çok satırlı).
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PERIOD_END_REFLECTION_POSTED', NULL, 10, true, 'Donem Sonu Gider Yansitma (7/A -> 632)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PERIOD_END_REFLECTION_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'NET_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('632.01','DEBIT',1), ('771.01','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='PERIOD_END_REFLECTION_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'ACCT_CORPORATE_TAX_RATE', 'DECIMAL', '25',
       'Kurumlar vergisi oranı % - dönem sonu 691 (Vergi Karşılığı) tahakkukunda kullanılır.',
       true, 'Kurumlar Vergisi Oranı', '', '%'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='ACCT_CORPORATE_TAX_RATE');
