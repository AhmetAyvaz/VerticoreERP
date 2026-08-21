-- =====================================================================
-- MUSTERI/TEDARIKCI GRUP YONETIMI (bkz. GÖREV bölüm 1-2)
-- Eski "Sistem Tanimlamalari > Cari Tanimlari" (master_data_items,
-- category=CUSTOMER_GROUP/SUPPLIER_GROUP - duz/hiyerarsisiz liste, bkz.
-- PROGRESS.md madde 38/V17) ekraninin yerini, en fazla 2 seviyeli
-- (Ana Grup / Alt Grup) gercek bir hiyerarsi tasiyan `party_groups`
-- tablosu alir. Veri gocu stratejisi (GÖREV bölüm 1.2): eski TUM
-- gruplar (aktif+pasif) yeni yapiya `parent_id = NULL` (Ana Grup)
-- olarak aktarilir.
-- =====================================================================

CREATE TABLE party_groups (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    party_type VARCHAR(20) NOT NULL,
    name VARCHAR(150) NOT NULL,
    parent_id BIGINT REFERENCES party_groups(id),
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX ix_party_groups_company_type ON party_groups(company_id, party_type) WHERE is_deleted = false;
CREATE INDEX ix_party_groups_parent ON party_groups(parent_id) WHERE is_deleted = false;

-- bkz. GÖREV bölüm 1.2 - eski master_data_items(CUSTOMER_GROUP/SUPPLIER_GROUP) satirlarinin
-- TUMU (aktif+pasif) parent_id=NULL (Ana Grup) olarak aktarilir.
INSERT INTO party_groups (company_id, party_type, name, parent_id, is_deleted, created_at, updated_at)
SELECT company_id, 'CUSTOMER', name, NULL::bigint, false, now(), now()
FROM master_data_items
WHERE category = 'CUSTOMER_GROUP';

INSERT INTO party_groups (company_id, party_type, name, parent_id, is_deleted, created_at, updated_at)
SELECT company_id, 'SUPPLIER', name, NULL::bigint, false, now(), now()
FROM master_data_items
WHERE category = 'SUPPLIER_GROUP';

-- Eski Master Data satirlari artik hicbir dropdown'u beslemiyor (asagida field_definitions
-- guncellenip PARTY_GROUP: sentinel'ine geciyor) - MasterDataController'in "asla fiziksel
-- silme yok" kuraliyla tutarli olarak silinmez, yalnizca pasife alinir (bkz. GÖREV bölüm 1.1).
UPDATE master_data_items SET is_active = false, updated_at = now()
WHERE category IN ('CUSTOMER_GROUP', 'SUPPLIER_GROUP');

-- =====================================================================
-- customers.customer_group_id / suppliers.supplier_group_id
-- =====================================================================
ALTER TABLE customers ADD COLUMN customer_group_id BIGINT REFERENCES party_groups(id);
ALTER TABLE suppliers ADD COLUMN supplier_group_id BIGINT REFERENCES party_groups(id);

-- Mevcut serbest-metin degerler ada gore (case-insensitive) yeni Ana Gruplarla eslestirilir.
UPDATE customers c
SET customer_group_id = pg.id
FROM party_groups pg
WHERE pg.company_id = c.company_id
  AND pg.party_type = 'CUSTOMER'
  AND pg.parent_id IS NULL
  AND c.customer_group IS NOT NULL
  AND lower(trim(pg.name)) = lower(trim(c.customer_group));

UPDATE suppliers s
SET supplier_group_id = pg.id
FROM party_groups pg
WHERE pg.company_id = s.company_id
  AND pg.party_type = 'SUPPLIER'
  AND pg.parent_id IS NULL
  AND s.supplier_category IS NOT NULL
  AND lower(trim(pg.name)) = lower(trim(s.supplier_category));

-- Eski serbest-metin kolonlar veri gocu SONRASI kaldirilir (bkz. V15'teki AYNI ilke -
-- gercek veri once yeni yapiya tasinir, SONRA eski kolon DROP edilir).
ALTER TABLE customers DROP COLUMN customer_group;
ALTER TABLE suppliers DROP COLUMN supplier_category;

-- =====================================================================
-- field_definitions: eski serbest-metin/MASTER: alanlari yeni PARTY_GROUP: sentinel'ine gecer
-- (bkz. FieldDefinitionValidationService - MASTER: ile ayni desen, ama ID tabanli dogrulama).
-- =====================================================================
UPDATE field_definitions
SET field_key = 'customer_group_id', field_type = 'DROPDOWN', dropdown_options = 'PARTY_GROUP:CUSTOMER', updated_at = now()
WHERE screen_key = 'sales.customers.form' AND field_key = 'customer_group';

UPDATE field_definitions
SET field_key = 'supplier_group_id', field_type = 'DROPDOWN', dropdown_options = 'PARTY_GROUP:SUPPLIER', updated_at = now()
WHERE screen_key = 'purchases.suppliers.form' AND field_key = 'supplier_category';
