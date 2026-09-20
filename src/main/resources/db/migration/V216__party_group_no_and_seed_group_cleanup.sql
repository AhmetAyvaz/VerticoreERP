-- =====================================================================
-- Musteri/Tedarikci Grubu: (1) Grup No alani, (2) V17/V20 ile seed edilen
-- ornek gruplarin temizlenmesi.
--
-- Grup No = kullanicinin ekranlarda gordugu KIMLIK (MG-0001 / TG-0001,
-- Numarator Yonetimi'nden ayarlanir). Grup Adi (KURUMSAL, BAYI vb.) ayri bir
-- etikettir. Teknik `id` ve tum baglantilar (customers/suppliers/kampanya/
-- anlasma/fiyat listesi/hesap eslestirme) ESKI GIBI `party_groups.id` ile
-- kalir - Grup No yalnizca ek, gorunur bir kimliktir.
-- =====================================================================

ALTER TABLE party_groups ADD COLUMN group_no VARCHAR(50);

-- ---------------------------------------------------------------------
-- 1. V17/V20'nin seed ettigi ornek gruplarin temizlenmesi (yeni kurulumlarda
-- her seferinde geri geliyordu). Uygulamanin diger yerlerindeki silme
-- davranisiyla (is_deleted) tutarli olarak FIZIKSEL silinmez, soft-delete
-- edilir: anlasma / fiyat listesi / hesap eslestirme gibi `party_groups.id`'ye
-- FK'siz (polimorfik) referans veren kayitlarin id'si boylece asili kalmaz.
-- Baglantilar bos'a cekilir (musteri/tedarikci grubu, kampanya hedef grubu).
-- ---------------------------------------------------------------------
CREATE TEMP TABLE _seed_party_groups AS
SELECT id FROM party_groups
WHERE is_deleted = false
  AND parent_id IS NULL
  AND (
       (party_type = 'CUSTOMER' AND name IN ('KURUMSAL', 'BIREYSEL', 'BAYI', 'PERAKENDE'))
    OR (party_type = 'SUPPLIER' AND name IN ('YERLI URETICI', 'ITHALATCI', 'DAGITICI', 'HIZMET SAGLAYICI'))
  );

UPDATE customers SET customer_group_id = NULL
WHERE customer_group_id IN (SELECT id FROM _seed_party_groups);

UPDATE suppliers SET supplier_group_id = NULL
WHERE supplier_group_id IN (SELECT id FROM _seed_party_groups);

UPDATE campaign_conditions SET target_customer_group_id = NULL
WHERE target_customer_group_id IN (SELECT id FROM _seed_party_groups);

UPDATE party_groups SET is_deleted = true, updated_at = now()
WHERE id IN (SELECT id FROM _seed_party_groups);

-- ---------------------------------------------------------------------
-- 2. Grup No numaratorleri (her mevcut sirket icin). Yeni sirketler
-- CompanyProvisioningService#cloneNumerators ile sablon sirketten kopyalar.
-- ---------------------------------------------------------------------
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT c.id, 'CUSTOMER_GROUP_CODE', 'Musteri Grup No', 'MG', '-', 4, 0, false, false
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = 'CUSTOMER_GROUP_CODE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT c.id, 'SUPPLIER_GROUP_CODE', 'Tedarikci Grup No', 'TG', '-', 4, 0, false, false
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = 'SUPPLIER_GROUP_CODE');

-- ---------------------------------------------------------------------
-- 3. Mevcut gruplara sirket+tip bazinda id sirasiyla Grup No verilir, sayac
-- son numaraya cekilir. Az once silinen seed gruplar numara SIRASINI
-- TUKETMEZ (yoksa yeni kurulumda ilk gercek grup MG-0005 ile baslardi) -
-- onlara yalnizca benzersizlik icin 'SIL-<id>' verilir.
-- ---------------------------------------------------------------------
UPDATE party_groups g
SET group_no = 'SIL-' || g.id
WHERE g.id IN (SELECT id FROM _seed_party_groups);

UPDATE party_groups g
SET group_no = CASE g.party_type WHEN 'CUSTOMER' THEN 'MG' ELSE 'TG' END || '-' || lpad(r.rn::text, 4, '0')
FROM (
    SELECT id, row_number() OVER (PARTITION BY company_id, party_type ORDER BY id) AS rn
    FROM party_groups
    WHERE id NOT IN (SELECT id FROM _seed_party_groups)
) r
WHERE g.id = r.id;

UPDATE numerators n
SET current_counter = COALESCE((
    SELECT count(*) FROM party_groups g
    WHERE g.company_id = n.company_id
      AND g.party_type = CASE n.object_type WHEN 'CUSTOMER_GROUP_CODE' THEN 'CUSTOMER' ELSE 'SUPPLIER' END
      AND g.id NOT IN (SELECT id FROM _seed_party_groups)
), 0)
WHERE n.object_type IN ('CUSTOMER_GROUP_CODE', 'SUPPLIER_GROUP_CODE');

DROP TABLE _seed_party_groups;

ALTER TABLE party_groups ALTER COLUMN group_no SET NOT NULL;
CREATE UNIQUE INDEX ux_party_groups_company_type_group_no ON party_groups(company_id, party_type, group_no);
