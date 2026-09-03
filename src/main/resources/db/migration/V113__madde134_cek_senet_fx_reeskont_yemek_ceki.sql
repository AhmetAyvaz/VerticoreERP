-- bkz. PROGRESS madde 134 FAZ C / test_audit_results.md [TC-FIN-008] - dövizli çek/senet dönem
-- sonu FX değerleme + senet reeskontu (VUK 281/285) + yemek çeki firması cari komisyon/mutabakat.

-- ═══ 1. DÖVİZLİ ÇEK/SENET ═══
ALTER TABLE checks_notes ADD COLUMN IF NOT EXISTS currency      VARCHAR(3)     NOT NULL DEFAULT 'TRY';
-- kabul anındaki (deftere alınan) kur; değerlemede "eski kur" olarak kullanılır.
ALTER TABLE checks_notes ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(18,6);

-- ═══ 2. REESKONT TDHP HESAPLARI ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, x.type, x.lvl, x.nb, true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('122',    'ALACAK SENETLERI REESKONTU (-)',  '12',  'AKTIF', 'ANA_HESAP', 'CREDIT', false),
    ('122.01', 'ALACAK SENETLERI REESKONTU (-)',  '122', 'AKTIF', 'ALT_HESAP', 'CREDIT', true),
    ('322',    'BORC SENETLERI REESKONTU (-)',    '32',  'PASIF', 'ANA_HESAP', 'DEBIT',  false),
    ('322.01', 'BORC SENETLERI REESKONTU (-)',    '322', 'PASIF', 'ALT_HESAP', 'DEBIT',  true),
    ('647',    'REESKONT FAIZ GELIRLERI',         '64',  'GELIR', 'ANA_HESAP', 'CREDIT', false),
    ('647.01', 'REESKONT FAIZ GELIRLERI',         '647', 'GELIR', 'ALT_HESAP', 'CREDIT', true),
    ('657',    'REESKONT FAIZ GIDERLERI (-)',     '65',  'GIDER', 'ANA_HESAP', 'DEBIT',  false),
    ('657.01', 'REESKONT FAIZ GIDERLERI (-)',     '657', 'GIDER', 'ALT_HESAP', 'DEBIT',  true),
    ('653.02', 'YEMEK CEKI KOMISYON GIDERLERI',   '653', 'GIDER', 'ALT_HESAP', 'DEBIT',  true)
) AS x(code, name, parent, type, lvl, nb, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- 64/65 SINIF hesapları yoksa oluştur (sparse TDHP güvencesi)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, '6', x.type, 'SINIF', x.nb, true, false
FROM companies c
CROSS JOIN (VALUES
    ('64', 'DIGER FAALIYETLERDEN OLAGAN GELIR VE KARLAR', 'GELIR', 'CREDIT'),
    ('65', 'DIGER FAALIYETLERDEN OLAGAN GIDER VE ZARARLAR (-)', 'GIDER', 'DEBIT')
) AS x(code, name, type, nb)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- ═══ 3. NOTE REESKONT KOŞULARI ═══
CREATE TABLE IF NOT EXISTS note_rediscount_runs (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT        NOT NULL,
    valuation_date     DATE          NOT NULL,
    annual_rate_pct    NUMERIC(6,3)  NOT NULL,
    status             VARCHAR(15)   NOT NULL DEFAULT 'DRAFT',  -- DRAFT | POSTED | REVERSED
    total_receivable   NUMERIC(18,2) NOT NULL DEFAULT 0,
    total_payable      NUMERIC(18,2) NOT NULL DEFAULT 0,
    posted_entry_id    BIGINT,
    reversal_entry_id  BIGINT,
    created_at         TIMESTAMP     NOT NULL DEFAULT now(),
    created_by         BIGINT
);
CREATE TABLE IF NOT EXISTS note_rediscount_lines (
    id             BIGSERIAL PRIMARY KEY,
    run_id         BIGINT        NOT NULL REFERENCES note_rediscount_runs(id) ON DELETE CASCADE,
    check_note_id  BIGINT        NOT NULL,
    direction      VARCHAR(10)   NOT NULL,   -- ALINAN | VERILEN
    reference_label VARCHAR(160),
    nominal_amount NUMERIC(18,2) NOT NULL,
    days_to_maturity INT         NOT NULL,
    rediscount_amount NUMERIC(18,2) NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_note_rediscount_lines_run ON note_rediscount_lines (run_id);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'NOTE_REDISCOUNT_ANNUAL_RATE', 'DECIMAL', '42.0',
       'Senet reeskontunda kullanılan yıllık iç iskonto faiz oranı % (VUK 281/285 - TCMB avans faiz oranı veya sözleşme faizi). Reeskont = Nominal − Nominal ÷ (1 + faiz × gün ÷ 36500).',
       true, 'Senet Reeskont Yıllık Faiz Oranı', '', '%'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='NOTE_REDISCOUNT_ANNUAL_RATE');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', v.k, 'BOOLEAN', 'true', v.descr, true, v.title, '', ''
FROM companies c CROSS JOIN (VALUES
    ('NOTE_REDISCOUNT_ONLY_SENET', 'Reeskont yalnızca SENET (kambiyo senedi) enstrümanlarına uygulansın (çekler ihtiyari - Danıştay içtihadı). Kapalıysa çekler de reeskonta dahil edilir.', 'Reeskont Yalnızca Senet')
) AS v(k, descr, title)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key=v.k);

-- ═══ 4. YEMEK ÇEKİ FİRMASI CARİ + KOMİSYON + MUTABAKAT ═══
CREATE TABLE IF NOT EXISTS meal_ticket_providers (
    id                    BIGSERIAL PRIMARY KEY,
    company_id            BIGINT        NOT NULL,
    name                  VARCHAR(120)  NOT NULL,   -- Sodexo / Edenred / Multinet / Ticket / Setcard ...
    code                  VARCHAR(30),
    commission_rate       NUMERIC(6,3)  NOT NULL DEFAULT 0,   -- ciro payı komisyon oranı %
    commission_vat_rate   NUMERIC(5,2)  NOT NULL DEFAULT 20,
    receivable_account    VARCHAR(20)   NOT NULL DEFAULT '108.02',
    settlement_bank_account_id BIGINT,               -- hakediş ödemesinin yattığı banka
    settlement_day        INT,                       -- ayın kaçında ödeme yapılır (bilgi amaçlı)
    is_active             BOOLEAN       NOT NULL DEFAULT true,
    created_at            TIMESTAMP     NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_meal_ticket_providers_company ON meal_ticket_providers (company_id);

ALTER TABLE pos_receipt_payments ADD COLUMN IF NOT EXISTS meal_ticket_provider_id BIGINT;
ALTER TABLE pos_receipt_payments ADD COLUMN IF NOT EXISTS settlement_id           BIGINT;

CREATE TABLE IF NOT EXISTS meal_ticket_settlements (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT        NOT NULL,
    provider_id        BIGINT        NOT NULL,
    period_from        DATE          NOT NULL,
    period_to          DATE          NOT NULL,
    gross_amount       NUMERIC(18,2) NOT NULL DEFAULT 0,
    commission_amount  NUMERIC(18,2) NOT NULL DEFAULT 0,
    commission_vat     NUMERIC(18,2) NOT NULL DEFAULT 0,
    net_amount         NUMERIC(18,2) NOT NULL DEFAULT 0,
    bank_account_id    BIGINT,
    journal_entry_id   BIGINT,
    reversal_entry_id  BIGINT,
    status             VARCHAR(15)   NOT NULL DEFAULT 'POSTED',  -- POSTED | REVERSED
    created_at         TIMESTAMP     NOT NULL DEFAULT now(),
    created_by         BIGINT
);
CREATE INDEX IF NOT EXISTS ix_meal_ticket_settlements_provider ON meal_ticket_settlements (provider_id);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', v.k, 'STRING', v.val, v.descr, true, v.title, '', ''
FROM companies c CROSS JOIN (VALUES
    ('MEAL_TICKET_COMMISSION_EXPENSE_ACCOUNT', '653.02', 'Yemek çeki firması komisyon gideri TDHP hesabı (mutabakat/hakediş fişinde).', 'Yemek Çeki Komisyon Gider Hesabı'),
    ('MEAL_TICKET_COMMISSION_VAT_ACCOUNT',     '191.20', 'Yemek çeki komisyonuna ait indirilecek KDV TDHP hesabı.',                    'Yemek Çeki Komisyon KDV Hesabı')
) AS v(k, val, descr, title)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key=v.k);
