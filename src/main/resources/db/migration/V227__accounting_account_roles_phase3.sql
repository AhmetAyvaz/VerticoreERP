-- =====================================================================
-- Muhasebe Hesap Tanimlari - Asama 3: servislerde (duran varlik, senet reeskontu, yemek ceki, cek/senet
-- portfoyu, eski fire/zayi, kurus yuvarlama, satis iskontosu) sistem-parametresi veya kod ici SABIT
-- varsayilanla calisan hesaplar da "rol"e tasindi (bkz. AccountRole). MEVCUT sirketlerde bugunku fiili hesap
-- (sirket ilgili sistem parametresini ozellestirmisse O deger, degilse eski varsayilan) ACIK kayit olarak
-- yazilir; yeni sirketlerde roller bos baslar. Ayrica V224'te yazilmis fire/zayi rolleri, sirket ilgili
-- INV_SCRAP_* parametresini ozellestirmisse o degerle guncellenir.
-- =====================================================================

INSERT INTO accounting_account_roles (company_id, role_key, account_code)
SELECT c.id, r.role_key,
       COALESCE((SELECT NULLIF(btrim(sp.param_value), '') FROM system_parameters sp
                  WHERE sp.company_id = c.id AND sp.param_key = r.param_key LIMIT 1), r.default_code)
FROM companies c
CROSS JOIN (VALUES
    ('ASSET_DISPOSAL_COLLECTION', 'ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT', '100.01'),
    ('ASSET_DISPOSAL_GAIN', 'ASSET_DISPOSAL_GAIN_ACCOUNT', '679.03'),
    ('ASSET_DISPOSAL_LOSS', 'ASSET_DISPOSAL_LOSS_ACCOUNT', '689.03'),
    ('ASSET_REVALUATION_FUND', 'ASSET_REVALUATION_FUND_ACCOUNT', '522.01'),
    ('CHECK_RECEIVED_PORTFOLIO', 'FIN_CEK_ALINAN_ACCOUNT', '101.01'),
    ('NOTE_RECEIVED_PORTFOLIO', 'FIN_SENET_ALINAN_ACCOUNT', '121.01'),
    ('CHECK_ISSUED_PAYABLE', 'FIN_CEK_VERILEN_ACCOUNT', '103.01'),
    ('NOTE_ISSUED_PAYABLE', 'FIN_SENET_VERILEN_ACCOUNT', '321.01'),
    ('NOTE_RECEIVABLE_REDISCOUNT_CONTRA', NULL, '122.01'),
    ('NOTE_RECEIVABLE_REDISCOUNT_EXPENSE', NULL, '657.01'),
    ('NOTE_PAYABLE_REDISCOUNT_CONTRA', NULL, '322.01'),
    ('NOTE_PAYABLE_REDISCOUNT_INCOME', NULL, '647.01'),
    ('MEAL_TICKET_COMMISSION_EXPENSE', 'MEAL_TICKET_COMMISSION_EXPENSE_ACCOUNT', '653.02'),
    ('MEAL_TICKET_COMMISSION_VAT', 'MEAL_TICKET_COMMISSION_VAT_ACCOUNT', '191.20'),
    ('MEAL_TICKET_RECEIVABLE', 'MEAL_TICKET_RECEIVABLE_ACCOUNT', '108.02'),
    ('STOCK_SCRAP_STOCK', 'INV_SCRAP_STOCK_ACCOUNT', '153.01'),
    ('ROUNDING_GAIN', 'FIN_ROUNDING_GAIN_ACCOUNT', '679.01'),
    ('ROUNDING_LOSS', 'FIN_ROUNDING_LOSS_ACCOUNT', '689.01'),
    ('SALES_DISCOUNT', 'ACCOUNTING_SALES_DISCOUNT_ACCOUNT', '611.01')
) AS r(role_key, param_key, default_code)
WHERE NOT EXISTS (SELECT 1 FROM accounting_account_roles a WHERE a.company_id = c.id AND a.role_key = r.role_key);

-- V224'te literal yazilan fire/zayi rolleri: sirket INV_SCRAP_* parametresini ozellestirmisse o deger gecerlidir.
UPDATE accounting_account_roles a
SET account_code = btrim(sp.param_value), updated_at = now()
FROM system_parameters sp
WHERE sp.company_id = a.company_id
  AND NULLIF(btrim(sp.param_value), '') IS NOT NULL
  AND ((a.role_key = 'STOCK_SCRAP_EXPENSE' AND sp.param_key = 'INV_SCRAP_EXPENSE_ACCOUNT')
    OR (a.role_key = 'STOCK_SCRAP_VAT_OFFSET' AND sp.param_key = 'INV_SCRAP_VAT_ACCOUNT'));
