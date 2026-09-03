-- bkz. PROGRESS madde 135 / test_audit_results.md [TC-VERGI-105/106] - e-Serbest Meslek Makbuzu
-- (e-SMM) + e-Müstahsil Makbuzu (GVK 94 stopajı). Belge + stopaj otomasyonu + yevmiye.

CREATE TABLE IF NOT EXISTS professional_receipts (
    id                 BIGSERIAL PRIMARY KEY,
    company_id         BIGINT        NOT NULL,
    receipt_type       VARCHAR(15)   NOT NULL,        -- SMM | MUSTAHSIL
    receipt_number     VARCHAR(50)   NOT NULL,
    receipt_date       DATE          NOT NULL,
    party_name         VARCHAR(200)  NOT NULL,
    party_tckn         VARCHAR(11),
    party_id           BIGINT,                         -- ops. cari (tedarikçi) ile eşleşiyorsa
    description        VARCHAR(300),
    gross_amount       NUMERIC(18,2) NOT NULL,
    withholding_rate   NUMERIC(6,3)  NOT NULL,          -- SMM %20, müstahsil %2/%4
    withholding_amount NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_rate           NUMERIC(5,2)  NOT NULL DEFAULT 0, -- yalnız SMM (%20)
    vat_amount         NUMERIC(18,2) NOT NULL DEFAULT 0,
    net_payable        NUMERIC(18,2) NOT NULL DEFAULT 0,
    expense_account    VARCHAR(20),                     -- SMM: gider hesabı (770/760); müstahsil: 153
    cash_bank_account_id BIGINT,                        -- ödemenin çıktığı kasa/banka
    journal_entry_id   BIGINT,
    reversal_entry_id  BIGINT,
    status             VARCHAR(15)   NOT NULL DEFAULT 'POSTED',  -- POSTED | CANCELLED
    ettn               VARCHAR(100),
    created_at         TIMESTAMP     NOT NULL DEFAULT now(),
    created_by         BIGINT,
    UNIQUE (company_id, receipt_type, receipt_number)
);
CREATE INDEX IF NOT EXISTS ix_professional_receipts_company ON professional_receipts (company_id, receipt_date);

-- TDHP: GVK 94 Stopajı (ödenecek)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, '360', 'PASIF', 'ALT_HESAP', 'CREDIT', true, true
FROM companies c
CROSS JOIN (VALUES
    ('360.09', 'ODENECEK GVK 94 STOPAJI (SERBEST MESLEK / MUSTAHSIL)')
) AS x(code, name)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- 760 Pazarlama SDG yoksa güvence + 770 var (bkz. V103/V109). SMM gider varsayılanı 770.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, '770.30', 'SERBEST MESLEK HIZMET GIDERLERI', '770', 'GIDER', 'ALT_HESAP', 'DEBIT', true, true
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code='770.30');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', v.k, 'DECIMAL', v.val, v.descr, true, v.title, '', '%'
FROM companies c CROSS JOIN (VALUES
    ('TAX_SMM_WITHHOLDING_RATE', '20', 'e-SMM (serbest meslek) GVK 94 gelir vergisi stopaj oranı %.', 'e-SMM Stopaj Oranı'),
    ('TAX_MUSTAHSIL_WITHHOLDING_RATE', '2', 'e-Müstahsil (defter tutmayan çiftçiden alım) GVK 94 stopaj oranı % (borsa tescilli %1/%2, diğer %2/%4).', 'e-Müstahsil Stopaj Oranı')
) AS v(k, val, descr, title)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key=v.k);
