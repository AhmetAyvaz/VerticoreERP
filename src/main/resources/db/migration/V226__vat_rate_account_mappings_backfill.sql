-- =====================================================================
-- Muhasebe Hesap Tanimlari - Asama 2c (KDV): KDV oranina gore alt hesap artik kod ici formulle
-- (391.20, 600.18 vb.) SESSIZCE uretilmez - Vergi Hesap Baglantisi'nda o (taban, oran) icin ACIK bir kayit
-- yoksa belge onayi ENGELLENIR. Canlida hicbir islem durmasin diye, MEVCUT sirketlerde bugunku fiili hesap
-- (formul hesabi hesap planinda varsa o, yoksa taban.01) her (taban, oran) icin ACIK kayit olarak yazilir.
-- Tabanlar: 391 (hesaplanan KDV), 191 (indirilecek KDV), 610 (satistan iade), 600, 621, 153.
-- Oranlar: urunlerde kullanilan tum alis/satis KDV oranlari + {0,1,8,10,18,20}. Mevcut kayitlara dokunulmaz;
-- hesap planinda ne formul hesabi ne taban.01 varsa satir yazilmaz (acik, gorunur eksik).
-- =====================================================================

INSERT INTO vat_rate_account_mappings (company_id, base_code, rate_percent, target_account_code, is_active)
SELECT c.id, b.base_code, r.rate,
       COALESCE(
           (SELECT a.account_code FROM chart_of_accounts a
             WHERE a.company_id = c.id
               AND a.account_code = b.base_code || '.' ||
                   CASE WHEN r.rate < 0 THEN '00'
                        WHEN r.rate < 100 THEN lpad(r.rate::text, 2, '0')
                        ELSE r.rate::text END),
           (SELECT a.account_code FROM chart_of_accounts a
             WHERE a.company_id = c.id AND a.account_code = b.base_code || '.01')
       ),
       TRUE
FROM companies c
CROSS JOIN (VALUES ('391'), ('191'), ('610'), ('600'), ('621'), ('153')) AS b(base_code)
CROSS JOIN LATERAL (
    SELECT DISTINCT rate FROM (
        SELECT 0 AS rate UNION SELECT 1 UNION SELECT 8 UNION SELECT 10 UNION SELECT 18 UNION SELECT 20
        UNION SELECT round(COALESCE(p.sales_vat_rate, 0))::int FROM products p WHERE p.company_id = c.id AND p.is_deleted = false
        UNION SELECT round(COALESCE(p.purchase_vat_rate, 0))::int FROM products p WHERE p.company_id = c.id AND p.is_deleted = false
    ) x
) r
WHERE NOT EXISTS (SELECT 1 FROM vat_rate_account_mappings m
                   WHERE m.company_id = c.id AND m.base_code = b.base_code AND m.rate_percent = r.rate)
  AND COALESCE(
           (SELECT a.account_code FROM chart_of_accounts a
             WHERE a.company_id = c.id
               AND a.account_code = b.base_code || '.' ||
                   CASE WHEN r.rate < 0 THEN '00'
                        WHEN r.rate < 100 THEN lpad(r.rate::text, 2, '0')
                        ELSE r.rate::text END),
           (SELECT a.account_code FROM chart_of_accounts a
             WHERE a.company_id = c.id AND a.account_code = b.base_code || '.01')
       ) IS NOT NULL;
