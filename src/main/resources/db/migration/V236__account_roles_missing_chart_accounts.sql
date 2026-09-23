-- =====================================================================
-- madde 242 kapanis plani adim 1 (MUH-03 dogrulamasi sirasinda bulunan gercek hata):
-- V224/V227 mevcut sirketlere eski kod varsayilanlarini (191.20, 391.20, 770.01, 770.10) rol
-- olarak yazdi ama bu hesaplar bazi sirketlerin hesap planinda HIC yoktu. Yevmiye motoru rol
-- hesabinin hesap planinda varligini kontrol etmedigi icin Bordro/Kidem/e-SMM/Yemek Ceki/Fire
-- fisleri hesap planinda olmayan hesaplara yazilabiliyordu (mizan/e-Defter tutarsizligi).
-- Artik AccountRoleService#require bunu engelliyor; bu migration mevcut veriyi tutarli hale getirir.
-- Yalnizca rolun hesabi gercekten EKSIK olan sirket satirlarina dokunur.
--
-- (1) KDV rolleri: sirketin KENDI KDV Hesap Baglantisi (vat_rate_account_mappings) %20 icin hangi
--     hesabi seciyorsa (yoksa '<ana hesap>.01') o hesaba yonlendirilir - sirketin bugunku KDV
--     pratigiyle ayni hesap (ornegin sirket 1 tum oranlarda 191.01 / 391.01 kullaniyor).
-- (2) Bordro rolleri (770.01 Personel Ucret Giderleri, 770.10 Kidem/Ihbar Tazminati Giderleri):
--     motor bugune kadar da bu kodlara yaziyordu - davranis degismesin diye hesap plana EKLENIR
--     (ayni ana hesap altinda var olan bir kardes alt hesabin ozellikleriyle; kardes yoksa eklenmez,
--     ekranda "Hesap Yok" olarak kalir ve kullanici secer).
-- =====================================================================

WITH vat_roles(role_key, base_code) AS (
    VALUES ('SMM_INPUT_VAT', '191'), ('MEAL_TICKET_COMMISSION_VAT', '191'), ('STOCK_SCRAP_VAT_OFFSET', '391')
),
missing AS (
    SELECT r.id, r.company_id, v.base_code
    FROM accounting_account_roles r
    JOIN vat_roles v ON v.role_key = r.role_key
    WHERE NOT EXISTS (
        SELECT 1 FROM chart_of_accounts c
        WHERE c.company_id = r.company_id AND c.account_code = r.account_code AND NOT c.is_deleted)
),
target AS (
    SELECT m.id,
           COALESCE(
               (SELECT vm.target_account_code FROM vat_rate_account_mappings vm
                JOIN chart_of_accounts c ON c.company_id = vm.company_id AND c.account_code = vm.target_account_code
                     AND NOT c.is_deleted
                WHERE vm.company_id = m.company_id AND vm.base_code = m.base_code AND vm.rate_percent = 20
                  AND vm.is_active
                LIMIT 1),
               (SELECT c.account_code FROM chart_of_accounts c
                WHERE c.company_id = m.company_id AND c.account_code = m.base_code || '.01' AND NOT c.is_deleted)
           ) AS account_code
    FROM missing m
)
UPDATE accounting_account_roles r
SET account_code = t.account_code, updated_at = now()
FROM target t
WHERE r.id = t.id AND t.account_code IS NOT NULL;

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, is_active,
                               account_level, normal_balance, financial_statement_class, is_selectable, is_deleted)
SELECT r.company_id, r.account_code,
       CASE r.role_key WHEN 'PAYROLL_EXPENSE' THEN 'PERSONEL UCRET GIDERLERI'
                       ELSE 'KIDEM VE IHBAR TAZMINATI GIDERLERI' END,
       s.parent_code, s.account_type, true, s.account_level, s.normal_balance, s.financial_statement_class,
       s.is_selectable, false
FROM accounting_account_roles r
JOIN LATERAL (
    SELECT c.* FROM chart_of_accounts c
    WHERE c.company_id = r.company_id AND NOT c.is_deleted
      AND c.parent_code = split_part(r.account_code, '.', 1)
      AND c.account_level = 'ALT_HESAP'
    ORDER BY c.account_code LIMIT 1
) s ON true
WHERE r.role_key IN ('PAYROLL_EXPENSE', 'SEVERANCE_EXPENSE')
  AND r.account_code LIKE '%.%'
  AND NOT EXISTS (
      SELECT 1 FROM chart_of_accounts c
      WHERE c.company_id = r.company_id AND c.account_code = r.account_code);
