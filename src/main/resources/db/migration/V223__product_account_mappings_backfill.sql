-- =====================================================================
-- Muhasebe Hesap Tanimlari - Asama 1 (urun): urun/kategori hesap baglantisi olmayan urunle belge
-- onayi artik ENGELLENIR (kod ici KDV-orani formulune sessiz dusme kalkti). Canlida hicbir islem
-- durmasin diye, MEVCUT urunlerin bugunku fiili hesabi ACIK baglanti satiri olarak yazilir:
--   153 (Stok)         <- alis KDV oranina gore 153.<oran>, hesap planinda yoksa 153.01
--   600 (Satis Geliri) <- satis KDV oranina gore 600.<oran>, yoksa 600.01
--   621 (STMM)         <- satis KDV oranina gore 621.<oran>, yoksa 621.01
-- Kural: urun-ozel > kategori. Urunun kategorisinde AKTIF ve gecerli bir baglanti zaten varsa o baz kod
-- icin urun satiri YAZILMAZ (kategori baglantisi aynen gecerli kalir). Hesap planinda ne oran alt hesabi
-- ne .01 varsa satir yazilmaz - urun kullanicinin tanimlamasini bekler (acik, gorunur eksik).
-- Yeni sirketlerde bu migration bir sey yazmaz (urun yok); baglantilar kullanici tarafindan tanimlanir.
-- =====================================================================

INSERT INTO product_account_mappings (company_id, dimension_type, dimension_value_id, base_code, target_account_code, is_active)
SELECT p.company_id, 'URUN', p.id, b.base_code,
       COALESCE(
           (SELECT c.account_code FROM chart_of_accounts c
             WHERE c.company_id = p.company_id
               AND c.account_code = b.base_code || '.' ||
                   CASE WHEN r.rate < 0 THEN '00'
                        WHEN r.rate < 100 THEN lpad(r.rate::text, 2, '0')
                        ELSE r.rate::text END),
           (SELECT c.account_code FROM chart_of_accounts c
             WHERE c.company_id = p.company_id AND c.account_code = b.base_code || '.01')
       ) AS target,
       TRUE
FROM products p
CROSS JOIN (VALUES ('153'), ('600'), ('621')) AS b(base_code)
CROSS JOIN LATERAL (
    SELECT round(COALESCE(CASE WHEN b.base_code = '153' THEN p.purchase_vat_rate ELSE p.sales_vat_rate END, 0))::int AS rate
) r
WHERE p.is_deleted = false
  AND NOT EXISTS (
        SELECT 1 FROM product_account_mappings m
         WHERE m.company_id = p.company_id AND m.dimension_type = 'URUN'
           AND m.dimension_value_id = p.id AND m.base_code = b.base_code)
  AND NOT EXISTS (
        SELECT 1 FROM product_account_mappings m
          JOIN chart_of_accounts c ON c.company_id = m.company_id AND c.account_code = m.target_account_code
         WHERE m.company_id = p.company_id AND m.dimension_type = 'URUN_KATEGORISI'
           AND m.dimension_value_id = p.category_id AND m.base_code = b.base_code AND m.is_active = true)
  AND COALESCE(
           (SELECT c.account_code FROM chart_of_accounts c
             WHERE c.company_id = p.company_id
               AND c.account_code = b.base_code || '.' ||
                   CASE WHEN r.rate < 0 THEN '00'
                        WHEN r.rate < 100 THEN lpad(r.rate::text, 2, '0')
                        ELSE r.rate::text END),
           (SELECT c.account_code FROM chart_of_accounts c
             WHERE c.company_id = p.company_id AND c.account_code = b.base_code || '.01')
       ) IS NOT NULL;
