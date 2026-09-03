-- bkz. PROGRESS madde 135 / test_audit_results.md [TC-VERGI-050 / TC-VERGI-052] - ÖTV / Konaklama
-- Vergisi / ÖİV çoklu vergi motoru. ÖTV KDV matrahına DAHİL (matrah + ÖTV üzerinden KDV);
-- konaklama vergisi (%2) KDV matrahına DAHİL DEĞİL, ayrı satır.

ALTER TABLE products ADD COLUMN IF NOT EXISTS is_special_tax_liable   BOOLEAN       NOT NULL DEFAULT FALSE;
ALTER TABLE products ADD COLUMN IF NOT EXISTS special_tax_code        VARCHAR(20);          -- GİB ÖTV listesi (I/II/III/IV) veya OIV
ALTER TABLE products ADD COLUMN IF NOT EXISTS special_tax_rate        NUMERIC(9,4)  NOT NULL DEFAULT 0;   -- nispi %
ALTER TABLE products ADD COLUMN IF NOT EXISTS special_tax_fixed_amount NUMERIC(18,4) NOT NULL DEFAULT 0;  -- maktu (ana birim başına)

ALTER TABLE invoice_items          ADD COLUMN IF NOT EXISTS special_tax_amount NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS special_tax_amount NUMERIC(18,2) NOT NULL DEFAULT 0;

ALTER TABLE invoices          ADD COLUMN IF NOT EXISTS special_tax_total        NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices          ADD COLUMN IF NOT EXISTS accommodation_tax_rate   NUMERIC(5,2)  NOT NULL DEFAULT 0;
ALTER TABLE invoices          ADD COLUMN IF NOT EXISTS accommodation_tax_amount NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE purchase_invoices ADD COLUMN IF NOT EXISTS special_tax_total        NUMERIC(18,2) NOT NULL DEFAULT 0;

-- ═══ TDHP: Ödenecek Vergi ve Fonlar alt hesapları ═══
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, '360', 'PASIF', 'ALT_HESAP', 'CREDIT', true, true
FROM companies c
CROSS JOIN (VALUES
    ('360.05', 'ODENECEK OZEL TUKETIM VERGISI (OTV)'),
    ('360.06', 'ODENECEK KONAKLAMA VERGISI'),
    ('360.07', 'ODENECEK OZEL ILETISIM VERGISI (OIV)')
) AS x(code, name)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'TAX_ACCOMMODATION_RATE', 'DECIMAL', '2.0',
       'Konaklama vergisi oranı % (7194 s.K. - 1.1.2023''ten beri %2). Konaklama tesisi faturasında KDV matrahına DAHİL EDİLMEDEN ayrı gösterilir.',
       true, 'Konaklama Vergisi Oranı', '', '%'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='TAX_ACCOMMODATION_RATE');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'TAX_SPECIAL_ENABLED', 'BOOLEAN', 'false',
       'ÖTV / Konaklama / ÖİV çoklu vergi motoru aktif mi (ürün kartında ÖTV alanları + fatura dip toplamda özel vergi satırları).',
       true, 'Özel Vergiler (ÖTV/Konaklama) Aktif', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='TAX_SPECIAL_ENABLED');

-- ═══ ÖZEL VERGİ REKLASİFİKASYON YEVMİYE KURALI ═══
-- 600.01 BORÇ (ÖTV + konaklama = grand_total olarak taşınır) / 360.05 (ÖTV) + 360.06 (konaklama) ALACAK.
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'SPECIAL_TAX_POSTED', NULL, 10, true, 'Ozel Vergiler Reklasifikasyonu (OTV/Konaklama)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='SPECIAL_TAX_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('600.01', 'DEBIT',  'GRAND_TOTAL',            1),
    ('360.05', 'CREDIT', 'SPECIAL_TAX_TOTAL',      2),
    ('360.06', 'CREDIT', 'ACCOMMODATION_TAX_TOTAL', 3)
) AS x(acc, side, basis, ord)
WHERE r.event_type='SPECIAL_TAX_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- Fatura iptalinde ters kayıt.
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'SPECIAL_TAX_CANCELLED', NULL, 10, true, 'Ozel Vergiler Reklasifikasyonu - Iptal'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='SPECIAL_TAX_CANCELLED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('360.05', 'DEBIT',  'SPECIAL_TAX_TOTAL',       1),
    ('360.06', 'DEBIT',  'ACCOMMODATION_TAX_TOTAL', 2),
    ('600.01', 'CREDIT', 'GRAND_TOTAL',             3)
) AS x(acc, side, basis, ord)
WHERE r.event_type='SPECIAL_TAX_CANCELLED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);
