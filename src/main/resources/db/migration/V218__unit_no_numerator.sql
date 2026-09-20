-- =====================================================================
-- Birim Tanimlama: Birim Kodu (unit_no) - Numarator Yonetimi'nden otomatik uretilir (BR-0001).
--
-- `units.code` (ADET, KG, LT...) artik ekranda "Birim Kisaltmasi"dir ve URUN KARTLARININ
-- baglanti anahtari olmaya (products.unit / secondary_unit / product_units.unit_code)
-- devam eder - DEGISTIRILMEZ. `unit_no` yalnizca ek, gorunur bir kimliktir.
-- =====================================================================

ALTER TABLE units ADD COLUMN unit_no VARCHAR(50);

-- Her mevcut sirket icin numarator (yeni sirketler CompanyProvisioningService#cloneNumerators ile kopyalar).
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT c.id, 'UNIT_CODE', 'Birim Kodu', 'BR', '-', 4, 0, false, false
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = 'UNIT_CODE');

-- Mevcut birimlere sirket bazinda id sirasiyla numara verilir, sayac son numaraya cekilir.
UPDATE units u
SET unit_no = 'BR-' || lpad(r.rn::text, 4, '0')
FROM (
    SELECT id, row_number() OVER (PARTITION BY company_id ORDER BY id) AS rn
    FROM units
) r
WHERE u.id = r.id;

UPDATE numerators n
SET current_counter = COALESCE((SELECT count(*) FROM units u WHERE u.company_id = n.company_id), 0)
WHERE n.object_type = 'UNIT_CODE';

ALTER TABLE units ALTER COLUMN unit_no SET NOT NULL;
CREATE UNIQUE INDEX ux_units_company_unit_no ON units (company_id, unit_no);
