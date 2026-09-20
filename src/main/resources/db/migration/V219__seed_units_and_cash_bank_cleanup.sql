-- =====================================================================
-- Hardcode (seed) kayitlarin temizlenmesi: kullanicinin kendi tanimlamadigi kayitlar
-- her yeni kurulumda kendiliginden geliyordu.
--   1. Birimler: V189'un her sirket icin seed ettigi 15 cekirdek birim (ADET..SET).
--   2. Kasa/Banka: V2'nin seed ettigi "Ana Kasa" (100.01) ve "Tedarikci Odeme Hesabi" (102.01).
-- Kullanimdaki kayitlar (urun karti / hareket) silinmez - veri butunlugu korunur.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Seed birimler (units'te is_deleted yok - UnitService de fiziksel siler).
-- Ürün kartinda (ana/ikincil birim, alternatif birim) kullanilan birim silinmez.
-- ---------------------------------------------------------------------
DELETE FROM units u
WHERE u.is_system = true
  AND u.code IN ('ADET','KG','LT','M','M2','M3','TON','KOLI','PAKET','CUVAL','KUTU','PALET','DUZINE','TORBA','SET')
  AND NOT EXISTS (SELECT 1 FROM products p WHERE p.company_id = u.company_id AND p.is_deleted = false
                  AND (upper(p.unit) = upper(u.code) OR upper(p.secondary_unit) = upper(u.code)))
  AND NOT EXISTS (SELECT 1 FROM product_units pu WHERE pu.company_id = u.company_id
                  AND upper(pu.unit_code) = upper(u.code));

-- Seed'ler numara sirasini tuketmesin: sayac, kalan birimlerin en buyuk numarasina cekilir
-- (kalan yoksa 0 - ilk kullanici birimi BR-0001 olur).
UPDATE numerators n
SET current_counter = COALESCE((
        SELECT max(substring(u.unit_no from '[0-9]+$')::int)
        FROM units u WHERE u.company_id = n.company_id), 0)
WHERE n.object_type = 'UNIT_CODE';

-- ---------------------------------------------------------------------
-- 2. Seed kasa/banka hesaplari (soft-delete). Hareketi (tahsilat/odeme, cek-senet,
-- virman) olan ya da bakiyesi sifir olmayan hesap silinmez.
-- ---------------------------------------------------------------------
UPDATE cash_bank_accounts c
SET is_deleted = true
WHERE c.is_deleted = false
  AND c.company_id = 1
  AND (c.id, c.account_name, c.account_code) IN (
        (1, 'Ana Kasa', '100.01'),
        (2, 'Tedarikci Odeme Hesabi', '102.01'))
  AND COALESCE(c.current_balance, 0) = 0
  AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.cash_bank_account_id = c.id)
  AND NOT EXISTS (SELECT 1 FROM checks_notes k WHERE k.cash_bank_account_id = c.id)
  AND NOT EXISTS (SELECT 1 FROM internal_transfers t WHERE t.source_account_id = c.id OR t.target_account_id = c.id);
