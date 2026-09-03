-- bkz. PROGRESS madde 133 FAZ B / test_audit_results.md [TC-POS-003 / TC-POS-004] - POS parçalı
-- ödeme: 2 bileşen (nakit/kart) yerine N bileşen (Nakit + Kart + Yemek Çeki + Açık Hesap + ...).

CREATE TABLE IF NOT EXISTS pos_receipt_payments (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL,
    receipt_id      BIGINT       NOT NULL,
    method          VARCHAR(20)  NOT NULL,   -- NAKIT | KREDI_KARTI | ACIK_HESAP | YEMEK_CEKI | HEDIYE_CEKI | HAVALE
    amount          NUMERIC(18,2) NOT NULL,
    account_id      BIGINT,                  -- ilgili kasa/banka/POS kartı (opsiyonel)
    reference       VARCHAR(120),            -- slip no / çek firması / cari referansı
    sort_order      INT          NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS ix_pos_receipt_payments_receipt ON pos_receipt_payments (receipt_id);

ALTER TABLE sales_pos_receipts ADD COLUMN IF NOT EXISTS paid_amount NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE sales_pos_receipts ADD COLUMN IF NOT EXISTS open_amount NUMERIC(18,2) NOT NULL DEFAULT 0;

-- ═══ 108 alt hesapları (yemek çeki / hediye çeki) ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, '108', a.account_type, 'ALT_HESAP', 'DEBIT', true, true
FROM companies c
JOIN chart_of_accounts a ON a.company_id=c.id AND a.account_code='108'
CROSS JOIN (VALUES ('108.02','YEMEK CEKI ALACAKLARI'), ('108.03','HEDIYE CEKI ALACAKLARI')) AS x(code, name)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

-- ═══ POS TAHSİLAT YEVMİYE KURALI (bileşen bazında) ═══
-- Her ödeme bileşeni için ayrı, dengeli bir fiş: [bileşen hesabı] BORÇ / 120.01 (Alıcılar) ALACAK.
-- Açık hesap bileşeni için fiş ÜRETİLMEZ (cari borç gün sonu faturasıyla 120'de kalır).
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'POS_RECEIPT_POSTED', NULL, 10, true, 'POS Kasa Fisi Tahsilati (bilesen)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='POS_RECEIPT_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, 'GRAND_TOTAL', x.ord
FROM posting_rules r
CROSS JOIN (VALUES ('{PARTY_ACCOUNT}','DEBIT',1), ('120.01','CREDIT',2)) AS x(acc, side, ord)
WHERE r.event_type='POS_RECEIPT_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- ═══ POS bileşen hesap eşlemesi (parametrik) ═══
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', v.k, 'STRING', v.val, v.descr, true, v.title, '', ''
FROM companies c CROSS JOIN (VALUES
    ('POS_ACCT_NAKIT',       '100.01', 'POS nakit tahsilat TDHP hesabı',       'POS Nakit Hesabı'),
    ('POS_ACCT_KREDI_KARTI', '108.01', 'POS kredi kartı slip TDHP hesabı',     'POS Kredi Kartı Hesabı'),
    ('POS_ACCT_YEMEK_CEKI',  '108.02', 'POS yemek çeki/kartı TDHP hesabı',     'POS Yemek Çeki Hesabı'),
    ('POS_ACCT_HEDIYE_CEKI', '108.03', 'POS hediye çeki TDHP hesabı',          'POS Hediye Çeki Hesabı'),
    ('POS_ACCT_HAVALE',      '102.01', 'POS havale/EFT tahsilat TDHP hesabı',  'POS Havale Hesabı')
) AS v(k, val, descr, title)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key=v.k);
