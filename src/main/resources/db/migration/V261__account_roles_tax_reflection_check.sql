-- 2. plan: beyanname (360.xx), gider yansitma (632/771) ve cek/senet cari hesaplari rol oldu; mevcut sirketlere bugunku fiili hesap yazilir.
INSERT INTO accounting_account_roles (company_id, role_key, account_code)
SELECT c.id, r.role_key, r.account_code
FROM companies c
CROSS JOIN (VALUES
    ('SPECIAL_TAX_PAYABLE_360_05', '360.05'),
    ('OIV_PAYABLE_360_07', '360.07'),
    ('INCOME_STAMP_TAX_PAYABLE_360_01', '360.01'),
    ('EXPENSE_REFLECTION_632', '632.01'),
    ('EXPENSE_REFLECTION_771', '771.01'),
    ('CHECK_PARTY_RECEIVABLE_120', '120.01'),
    ('CHECK_PARTY_PAYABLE_320', '320.01')
) AS r(role_key, account_code)
WHERE NOT EXISTS (SELECT 1 FROM accounting_account_roles a WHERE a.company_id = c.id AND a.role_key = r.role_key);
