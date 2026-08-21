-- =====================================================================
-- STOK KATEGORI ILISKI LISTESI - SINIRSIZ HIYERARSI (bkz. GÖREV bölüm 3)
-- `products.category_code` (serbest metin, hiyerarsisiz - bkz. V19) yerini
-- gercek, sinirsiz derinlikte bir agac (`categories`) alir. Isim
-- senkronizasyon darbogazini onlemek icin `path` ID TABANLI tutulur
-- (orn. "/1/14/53/") - bir kategorinin ADI degistiginde hicbir baska
-- satir guncellenmez (bkz. GÖREV bölüm 3.A).
-- =====================================================================

CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    parent_id BIGINT REFERENCES categories(id),
    path VARCHAR(500),
    status BOOLEAN NOT NULL DEFAULT true,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

-- Ayni ust kategori altinda ayni isimde iki kategori olamaz (kok seviyede parent_id NULL
-- oldugundan coalesce ile 0'a esitlenir - Postgres UNIQUE index'te NULL != NULL kuralini asar).
CREATE UNIQUE INDEX ux_categories_company_parent_name
    ON categories(company_id, COALESCE(parent_id, 0), lower(name))
    WHERE is_deleted = false;

-- bkz. GÖREV bölüm 3.C.1/3.C.3 - alt agac sorgulari (dongusel-baglanti guard'i, reparent,
-- Recursive CTE rollup) `path LIKE 'onek%'` bicimindeki sorgular icin text_pattern_ops.
CREATE INDEX ix_categories_path ON categories(path text_pattern_ops) WHERE is_deleted = false;
CREATE INDEX ix_categories_parent ON categories(parent_id) WHERE is_deleted = false;

-- =====================================================================
-- products.category_id (eski serbest-metin category_code'un yerini alir)
-- =====================================================================
ALTER TABLE products ADD COLUMN category_id BIGINT REFERENCES categories(id);

-- Veri gocu: mevcut serbest-metin category_code degerleri icin (varsa) sirket basina
-- birer KOK kategori olusturulur, sonra urunler bu kategoriye baglanir - hicbir gercek
-- veri kaybedilmez, fabrikasyon kategori eklenmez (yalnizca zaten var olan kodlar).
INSERT INTO categories (company_id, name, parent_id, path, status, is_deleted, created_at, updated_at)
SELECT DISTINCT p.company_id, trim(p.category_code), NULL::bigint, ''::varchar, true, false, now(), now()
FROM products p
WHERE p.category_code IS NOT NULL AND trim(p.category_code) <> ''
  AND NOT EXISTS (
      SELECT 1 FROM categories c
      WHERE c.company_id = p.company_id AND c.parent_id IS NULL AND lower(c.name) = lower(trim(p.category_code))
  );

-- ID uretildikten SONRA path yazilir (bkz. sinif yorumu, CategoryService.create() ile AYNI iki-adimli desen).
UPDATE categories SET path = '/' || id || '/' WHERE path = '';

UPDATE products p
SET category_id = c.id
FROM categories c
WHERE c.company_id = p.company_id
  AND c.parent_id IS NULL
  AND p.category_code IS NOT NULL AND trim(p.category_code) <> ''
  AND lower(c.name) = lower(trim(p.category_code));

ALTER TABLE products DROP COLUMN category_code;

-- =====================================================================
-- field_definitions: category_code (serbest metin TEXT) -> category_id (gercek FK, CATEGORY:PRODUCT sentinel'i)
-- =====================================================================
UPDATE field_definitions
SET field_key = 'category_id',
    field_label = 'Kategori',
    field_type = 'DROPDOWN',
    dropdown_options = 'CATEGORY:PRODUCT',
    description = 'Urunun bagli oldugu stok kategorisi (Kategori Iliski Listesi - Stok Kurulumu).',
    updated_at = now()
WHERE screen_key = 'inventory.products.form' AND field_key = 'category_code';
