-- bkz. PROGRESS madde 140 - e-SMM / e-Müstahsil Makbuzu artık DRAFT→ONAY yaşam döngüsüyle ve
-- parametrik posting_rules (Yevmiye Otomasyonu) motoruyla çalışır; ProfessionalReceiptService'teki
-- 4 sabit Java hesap kodu (360.09/153.01/770.30/191.20) KALDIRILDI. Gerekli hesaplar zaten
-- V117__madde135_esmm_emustahsil.sql ile seed'lenmiş - burada yeni chart_of_accounts satırı YOK.
--
-- PostingContext.ofProfessionalReceipt eşlemesi: netTotal=brüt, vatTotal=KDV (yalnız SMM),
-- costTotal=stopaj (bordronun gelir vergisi stopajı ile AYNI alan), grandTotal=net ödenen.
-- Ödeme çıkan Kasa/Banka hesabı işleme özgü olduğundan {SELECTED_CASH_ACCOUNT} token'ı ile
-- extraFields.selected_account_code'dan çözülür.

-- ═══ e-Müstahsil Makbuzu (KDV'siz) ═══
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED', NULL, 10, true, 'e-Müstahsil Makbuzu Onayı'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('153.01', 'DEBIT',  'NET_TOTAL',  1),
    ('360.09', 'CREDIT', 'COST_TOTAL', 2),
    ('{SELECTED_CASH_ACCOUNT}', 'CREDIT', 'GRAND_TOTAL', 3)
) AS x(acc, side, basis, ord)
WHERE r.event_type='PROFESSIONAL_RECEIPT_MUSTAHSIL_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED', NULL, 10, true, 'e-Müstahsil Makbuzu İptal (ters kayıt)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('153.01', 'CREDIT', 'NET_TOTAL',  1),
    ('360.09', 'DEBIT',  'COST_TOTAL', 2),
    ('{SELECTED_CASH_ACCOUNT}', 'DEBIT', 'GRAND_TOTAL', 3)
) AS x(acc, side, basis, ord)
WHERE r.event_type='PROFESSIONAL_RECEIPT_MUSTAHSIL_CANCELLED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- ═══ e-Serbest Meslek Makbuzu (e-SMM, KDV sorumlu sıfatıyla indirilir) ═══
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PROFESSIONAL_RECEIPT_SMM_POSTED', NULL, 10, true, 'e-SMM Makbuzu Onayı'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PROFESSIONAL_RECEIPT_SMM_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('770.30', 'DEBIT',  'NET_TOTAL',  1),
    ('191.20', 'DEBIT',  'VAT_TOTAL',  2),
    ('360.09', 'CREDIT', 'COST_TOTAL', 3),
    ('{SELECTED_CASH_ACCOUNT}', 'CREDIT', 'GRAND_TOTAL', 4)
) AS x(acc, side, basis, ord)
WHERE r.event_type='PROFESSIONAL_RECEIPT_SMM_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PROFESSIONAL_RECEIPT_SMM_CANCELLED', NULL, 10, true, 'e-SMM Makbuzu İptal (ters kayıt)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PROFESSIONAL_RECEIPT_SMM_CANCELLED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r CROSS JOIN (VALUES
    ('770.30', 'CREDIT', 'NET_TOTAL',  1),
    ('191.20', 'CREDIT', 'VAT_TOTAL',  2),
    ('360.09', 'DEBIT',  'COST_TOTAL', 3),
    ('{SELECTED_CASH_ACCOUNT}', 'DEBIT', 'GRAND_TOTAL', 4)
) AS x(acc, side, basis, ord)
WHERE r.event_type='PROFESSIONAL_RECEIPT_SMM_CANCELLED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);
