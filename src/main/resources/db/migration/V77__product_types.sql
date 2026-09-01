-- =====================================================================
-- PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" (dinamik tanım modülü).
--
-- Eski sabit dropdown (TICARI_MAL / HAMMADDE / YARI_MAMUL / MAMUL / HIZMET)
-- yerine şirket-bazlı, CRUD'lu bir tanım tablosu. Mevcut `products.product_type`
-- (serbest string) DEĞİŞMEZ - yeni tablonun `code` alanı o string ile birebir
-- eşleşir, böylece mevcut ürün kartları etkilenmez.
--
-- Yapısal desen: `categories` tablosuyla aynı (company_id + status + is_deleted).
-- =====================================================================

CREATE TABLE product_types (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    code VARCHAR(30) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    -- HIZMET gibi kod seviyesinde özel iş kuralı taşıyan çekirdek tipler
    -- silinemez (yalnızca pasife alınır) - bkz. ProductTypeService.delete.
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    status BOOLEAN NOT NULL DEFAULT TRUE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_product_types_company_code
    ON product_types (company_id, lower(code)) WHERE is_deleted = FALSE;

-- Mevcut sabit 5 tipi her şirket için seed'le (products.product_type string'leriyle birebir).
INSERT INTO product_types (company_id, code, name, description, is_system, sort_order)
SELECT c.id, t.code, t.tname, t.descr, t.is_system, t.ord
FROM companies c
CROSS JOIN (VALUES
    ('TICARI_MAL', 'Ticari Mal', 'Alınıp satılan hazır ticari ürün',          FALSE, 10),
    ('HAMMADDE',   'Hammadde',   'Üretimde kullanılan girdi malzemesi',       FALSE, 20),
    ('YARI_MAMUL', 'Yarı Mamul', 'Üretim sürecinde oluşan ara ürün',          FALSE, 30),
    ('MAMUL',      'Mamul',      'Üretimi tamamlanmış nihai ürün',            FALSE, 40),
    ('HIZMET',     'Hizmet',     'Stoksuz hizmet kalemi (özel iş kuralı)',    TRUE,  50)
) AS t(code, tname, descr, is_system, ord);
