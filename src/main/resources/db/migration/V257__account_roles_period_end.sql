-- Parametre yapisi: KDV mahsubu ve donem sonu hesaplari rol oldu; mevcut sirketlere bugunku fiili hesap yazilir.
INSERT INTO accounting_account_roles (company_id, role_key, account_code)
SELECT c.id, r.role_key, r.account_code
FROM companies c
CROSS JOIN (VALUES
    ('VAT_CARRY_190', '190.01'),
    ('VAT_PAYABLE_360_02', '360.02'),
    ('PERIOD_RESULT_690', '690.01'),
    ('NET_PROFIT_590', '590.01'),
    ('NET_LOSS_591', '591.01'),
    ('TAX_PROVISION_PAYABLE_370', '370.01')
) AS r(role_key, account_code)
WHERE NOT EXISTS (SELECT 1 FROM accounting_account_roles a WHERE a.company_id = c.id AND a.role_key = r.role_key);
