-- =====================================================================
-- madde 242 kapanis plani adim 1 (MUH-03 dogrulamasi): Muhasebe Hesap Tanimlari Asama 2a/3
-- (V224/V227) sonrasi yevmiye motoru bu hesaplari YALNIZCA accounting_account_roles'tan okuyor;
-- asagidaki system_parameters satirlarini artik hicbir kod okumuyor. Sistem Kontrol Paneli'nde
-- "degistirilebilir" gorunup hicbir etkisi olmayan (kullaniciyi yaniltan) veri tekrari -
-- V234 (e-Defter) ile ayni ilke: tek kaynak Muhasebe Hesap Tanimlari.
--
-- Veri kaybi yok: V227 bu parametrelerin (ozellestirilmis olanlari dahil) degerlerini zaten role
-- yazdi. Tek istisna FX_PAYMENT_*_ACCOUNT (V198) - V227 kapsamina girmemisti; rolu tanimsiz bir
-- sirkette parametre degeri varsa once role tasinir (mevcut rol asla ezilmez).
-- =====================================================================

INSERT INTO accounting_account_roles (company_id, role_key, account_code, updated_at)
SELECT sp.company_id,
       CASE sp.param_key WHEN 'FX_PAYMENT_GAIN_ACCOUNT' THEN 'FX_GAIN' ELSE 'FX_LOSS' END,
       sp.param_value,
       now()
FROM system_parameters sp
WHERE sp.param_key IN ('FX_PAYMENT_GAIN_ACCOUNT', 'FX_PAYMENT_LOSS_ACCOUNT')
  AND sp.company_id IS NOT NULL
  AND COALESCE(TRIM(sp.param_value), '') <> ''
ON CONFLICT (company_id, role_key) DO NOTHING;

DELETE FROM system_parameters
WHERE param_key IN (
    'ACCOUNTING_SALES_DISCOUNT_ACCOUNT',
    'ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT', 'ASSET_DISPOSAL_GAIN_ACCOUNT',
    'ASSET_DISPOSAL_LOSS_ACCOUNT', 'ASSET_REVALUATION_FUND_ACCOUNT',
    'FIN_CEK_ALINAN_ACCOUNT', 'FIN_CEK_VERILEN_ACCOUNT',
    'FIN_SENET_ALINAN_ACCOUNT', 'FIN_SENET_VERILEN_ACCOUNT',
    'FIN_ROUNDING_GAIN_ACCOUNT', 'FIN_ROUNDING_LOSS_ACCOUNT',
    'FX_PAYMENT_GAIN_ACCOUNT', 'FX_PAYMENT_LOSS_ACCOUNT',
    'INV_SCRAP_EXPENSE_ACCOUNT', 'INV_SCRAP_STOCK_ACCOUNT', 'INV_SCRAP_VAT_ACCOUNT',
    'MEAL_TICKET_COMMISSION_EXPENSE_ACCOUNT', 'MEAL_TICKET_COMMISSION_VAT_ACCOUNT',
    'MEAL_TICKET_RECEIVABLE_ACCOUNT'
);
