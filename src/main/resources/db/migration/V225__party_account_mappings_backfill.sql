-- =====================================================================
-- Muhasebe Hesap Tanimlari - Asama 2b (cari): cari hesap baglantisi olmayan musteri/tedarikciyle belge onayi
-- artik ENGELLENIR (kod ici 120.01/320.01 varsayilanina sessiz dusme kalkti). Canlida hicbir islem
-- durmasin diye, baglantisi olmayan MEVCUT caricilere bugunku fiili hesap (120.01 / 320.01) ACIK kayit
-- olarak yazilir. Kural: cari-ozel > cari grubu; caride ya da grubunda AKTIF ve hesap planinda GECERLI bir
-- baglanti zaten varsa satir yazilmaz. Hesap planinda 120.01/320.01 yoksa yazilmaz (acik, gorunur eksik).
-- =====================================================================

INSERT INTO account_mapping_rules (company_id, party_type, dimension_type, dimension_value_id, target_account_code, is_active)
SELECT c.company_id, 'CUSTOMER', 'CARI', c.id, '120.01', TRUE
FROM customers c
WHERE c.is_deleted = false
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.company_id AND a.account_code = '120.01')
  AND NOT EXISTS (SELECT 1 FROM account_mapping_rules m
                   WHERE m.company_id = c.company_id AND m.party_type = 'CUSTOMER'
                     AND m.dimension_type = 'CARI' AND m.dimension_value_id = c.id)
  AND NOT EXISTS (SELECT 1 FROM account_mapping_rules m
                    JOIN chart_of_accounts a ON a.company_id = m.company_id AND a.account_code = m.target_account_code
                   WHERE m.company_id = c.company_id AND m.party_type = 'CUSTOMER'
                     AND m.dimension_type = 'CARI_GRUBU' AND m.dimension_value_id = c.customer_group_id
                     AND m.is_active = true);

INSERT INTO account_mapping_rules (company_id, party_type, dimension_type, dimension_value_id, target_account_code, is_active)
SELECT s.company_id, 'SUPPLIER', 'CARI', s.id, '320.01', TRUE
FROM suppliers s
WHERE s.is_deleted = false
  AND EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = s.company_id AND a.account_code = '320.01')
  AND NOT EXISTS (SELECT 1 FROM account_mapping_rules m
                   WHERE m.company_id = s.company_id AND m.party_type = 'SUPPLIER'
                     AND m.dimension_type = 'CARI' AND m.dimension_value_id = s.id)
  AND NOT EXISTS (SELECT 1 FROM account_mapping_rules m
                    JOIN chart_of_accounts a ON a.company_id = m.company_id AND a.account_code = m.target_account_code
                   WHERE m.company_id = s.company_id AND m.party_type = 'SUPPLIER'
                     AND m.dimension_type = 'CARI_GRUBU' AND m.dimension_value_id = s.supplier_group_id
                     AND m.is_active = true);
