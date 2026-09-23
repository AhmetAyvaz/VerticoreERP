-- =====================================================================
-- madde 242 kapanis plani adim 10 (test.md STK-05): Konsinye fisindeki maliyet artik nazim
-- (bilanco disi) hesaplara yevmiye olarak yazilir. Dort yeni Muhasebe Hesap Tanimi rolu:
--   CONSIGNMENT_OUT_GOODS / CONSIGNMENT_OUT_CONTRA : musteriye konsinye verilen mallar (borc/alacak)
--   CONSIGNMENT_IN_GOODS  / CONSIGNMENT_IN_CONTRA  : tedarikciden konsinye alinan emanet mallar
-- Rol tanimsizsa konsinye fisi onaylanamaz (AccountRoleService#require). Mevcut sirketlerde konsinye
-- akisi durmasin diye hesap planina 900/901 nazim hesaplari eklenir ve roller bunlara baglanir
-- (yeni sirket hesap planini sablon sirketten kopyalar; rolleri kullanici tanimlar).
--
-- Konsinye bakiyesinin nazim hesaptaki degeri (memo_value) bakiye ile birlikte izlenir: Konsinye
-- Sat/Al faturasi kapatilan miktar oraninda degeri kapatir; kapatilan tutar kaleme yazilir ki fatura
-- iptalinde birebir geri acilsin.
-- =====================================================================

ALTER TABLE consignment_balances ADD COLUMN IF NOT EXISTS memo_value NUMERIC(18, 2) NOT NULL DEFAULT 0;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS consignment_memo_value NUMERIC(18, 2);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS consignment_memo_value NUMERIC(18, 2);

WITH accounts(account_code, account_name, parent_code, account_level, normal_balance, is_selectable) AS (
    VALUES ('900', 'BORCLU NAZIM HESAPLAR', NULL, 'ANA_HESAP', 'DEBIT', false),
           ('900.01', 'KONSINYE VERILEN MALLAR', '900', 'ALT_HESAP', 'DEBIT', true),
           ('900.02', 'KONSINYE EMANET MALLAR', '900', 'ALT_HESAP', 'DEBIT', true),
           ('901', 'ALACAKLI NAZIM HESAPLAR', NULL, 'ANA_HESAP', 'CREDIT', false),
           ('901.01', 'KONSINYE VERILEN MALLAR ALACAKLISI', '901', 'ALT_HESAP', 'CREDIT', true),
           ('901.02', 'KONSINYE EMANET MALLAR ALACAKLISI', '901', 'ALT_HESAP', 'CREDIT', true)
)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, is_active,
                               account_level, normal_balance, financial_statement_class, is_selectable, is_deleted)
SELECT co.company_id, a.account_code, a.account_name, a.parent_code, NULL, true, a.account_level, a.normal_balance,
       NULL, a.is_selectable, false
FROM (SELECT DISTINCT company_id FROM chart_of_accounts WHERE company_id IS NOT NULL) co
CROSS JOIN accounts a
WHERE NOT EXISTS (
    SELECT 1 FROM chart_of_accounts c WHERE c.company_id = co.company_id AND c.account_code = a.account_code);

WITH roles(role_key, account_code) AS (
    VALUES ('CONSIGNMENT_OUT_GOODS', '900.01'), ('CONSIGNMENT_OUT_CONTRA', '901.01'),
           ('CONSIGNMENT_IN_GOODS', '900.02'), ('CONSIGNMENT_IN_CONTRA', '901.02')
)
INSERT INTO accounting_account_roles (company_id, role_key, account_code)
SELECT c.company_id, r.role_key, r.account_code
FROM roles r
JOIN chart_of_accounts c ON c.account_code = r.account_code AND NOT c.is_deleted
WHERE NOT EXISTS (
    SELECT 1 FROM accounting_account_roles x WHERE x.company_id = c.company_id AND x.role_key = r.role_key);
