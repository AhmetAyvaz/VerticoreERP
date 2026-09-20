-- bkz. test.md SAT-03/MUH-03 - motor tarafi zaten 600/153 ile AYNI VAT-orani token mekanizmasini
-- kullaniyor ({PRODUCT_SUBACCOUNT_621}, PostingBlueprintRegistry) - eksik olan sadece VERI: 621
-- (Satilan Ticari Mallar Maliyeti) icin V73'un 600/153'e yaptigi gibi KDV orani alt hesaplari hic
-- seedlenmemisti, bu yuzden her %20 KDV'li satista "621.20 tanimli degil" uyarisi dusuyordu.
-- 621.01 (zaten var) fallback/varsayilan hesap olarak KALIR, dokunulmaz.
INSERT INTO chart_of_accounts
    (company_id, account_code, account_name, parent_code, account_type, is_active,
     account_level, normal_balance, is_selectable, is_deleted)
SELECT c.company_id, s.suffix_code, s.account_name, '621', 'GIDER', true,
       'ALT_HESAP', NULL, true, false
FROM (SELECT DISTINCT company_id FROM chart_of_accounts WHERE account_code = '621') c
CROSS JOIN (VALUES
    ('621.00', '%0 (İstisna) Satılan Ticari Mallar Maliyeti'),
    ('621.10', '%10 KDV''Lİ Satılan Ticari Mallar Maliyeti'),
    ('621.20', '%20 KDV''Lİ Satılan Ticari Mallar Maliyeti')
) AS s(suffix_code, account_name)
WHERE NOT EXISTS (
    SELECT 1 FROM chart_of_accounts x
     WHERE x.company_id = c.company_id AND x.account_code = s.suffix_code);
