-- Sayım farkı (VUK/TDHP): sebebi bilinmeyen noksan 197 Sayım ve Tesellüm Noksanları'nda, fazla 397 Sayım ve Tesellüm
-- Fazlalıkları'nda geçici izlenir (gelir/gidere doğrudan yazılmaz). Noksan malın indirilen KDV'si 191.20'ye alacak yazılarak
-- iptal edilir. Hesaplar Yevmiye Otomasyonu kurallarıdır; şirket isterse buradan farklı hesaba bağlar.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active)
SELECT c.id, x.code, x.name, x.parent, x.type, 'ALT_HESAP', x.nb, true
FROM companies c CROSS JOIN (VALUES
    ('197.01', 'SAYIM VE TESELLÜM NOKSANLARI', '197', 'AKTIF', 'DEBIT'),
    ('397.01', 'SAYIM VE TESELLÜM FAZLALIKLARI', '397', 'PASIF', 'CREDIT')
) AS x(code, name, parent, type, nb)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.id AND a.account_code = x.code);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, e.ev, NULL, 10, true, e.nm
FROM companies c CROSS JOIN (VALUES
    ('STOCK_COUNT_SHORTAGE_APPROVED',  'Sayım Noksanı (197 + KDV düzeltmesi)'),
    ('STOCK_COUNT_SHORTAGE_CANCELLED', 'Sayım Noksanı İptal (ters kayıt)'),
    ('STOCK_COUNT_OVERAGE_APPROVED',   'Sayım Fazlası (397)'),
    ('STOCK_COUNT_OVERAGE_CANCELLED',  'Sayım Fazlası İptal (ters kayıt)')
) AS e(ev, nm)
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id = c.id AND r.event_type = e.ev);

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord FROM posting_rules r JOIN (VALUES
    ('STOCK_COUNT_SHORTAGE_APPROVED',  '197.01',                  'DEBIT',  'COST_TOTAL', 1),
    ('STOCK_COUNT_SHORTAGE_APPROVED',  '{PRODUCT_SUBACCOUNT_153}', 'CREDIT', 'COST_TOTAL', 2),
    ('STOCK_COUNT_SHORTAGE_APPROVED',  '197.01',                  'DEBIT',  'VAT_TOTAL',  3),
    ('STOCK_COUNT_SHORTAGE_APPROVED',  '191.20',                  'CREDIT', 'VAT_TOTAL',  4),
    ('STOCK_COUNT_SHORTAGE_CANCELLED', '{PRODUCT_SUBACCOUNT_153}', 'DEBIT',  'COST_TOTAL', 1),
    ('STOCK_COUNT_SHORTAGE_CANCELLED', '197.01',                  'CREDIT', 'COST_TOTAL', 2),
    ('STOCK_COUNT_SHORTAGE_CANCELLED', '191.20',                  'DEBIT',  'VAT_TOTAL',  3),
    ('STOCK_COUNT_SHORTAGE_CANCELLED', '197.01',                  'CREDIT', 'VAT_TOTAL',  4),
    ('STOCK_COUNT_OVERAGE_APPROVED',   '{PRODUCT_SUBACCOUNT_153}', 'DEBIT',  'COST_TOTAL', 1),
    ('STOCK_COUNT_OVERAGE_APPROVED',   '397.01',                  'CREDIT', 'COST_TOTAL', 2),
    ('STOCK_COUNT_OVERAGE_CANCELLED',  '397.01',                  'DEBIT',  'COST_TOTAL', 1),
    ('STOCK_COUNT_OVERAGE_CANCELLED',  '{PRODUCT_SUBACCOUNT_153}', 'CREDIT', 'COST_TOTAL', 2)
) AS x(ev, acc, side, basis, ord) ON r.event_type = x.ev
WHERE NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id = r.id);
