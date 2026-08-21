-- =====================================================================
-- NUMARATOR YONETIMI, ASENKRON BARKOD URETIMI VE DINAMIK BARKOD
-- ESLESTIRME MIMARISI (bkz. GÖREV, madde 45).
-- =====================================================================

-- =====================================================================
-- A. numerators - bkz. GÖREV bölüm 1. Her (company_id, object_type) icin
-- TEK satir; prefix/separator/padding/atomik sayac BIRLIKTE tutulur.
-- =====================================================================
CREATE TABLE numerators (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    object_type VARCHAR(40) NOT NULL,
    label VARCHAR(150) NOT NULL,
    prefix VARCHAR(100) NOT NULL DEFAULT '',
    separator VARCHAR(5) NOT NULL DEFAULT '',
    padding INTEGER NOT NULL DEFAULT 6,
    current_counter BIGINT NOT NULL DEFAULT 0,
    yearly_reset BOOLEAN NOT NULL DEFAULT false,
    last_reset_year INTEGER,
    is_ean13 BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_numerators_company_object_type ON numerators(company_id, object_type);

-- bkz. GÖREV bölüm 1 - PRD'nin ornek listesiyle (Stok Kodu, Fatura, Siparis, Irsaliye, Barkod)
-- tutarli TUM nesne turleri seed edilir; yalnizca PRODUCT_STOCK_CODE ve PRODUCT_BARCODE bu
-- gorevde gercek uretime BAGLANDI (bkz. NumeratorObjectType sinif yorumu) - digerleri ekranda
-- tanimlanabilir/duzenlenebilir durur, mevcut Fatura/Irsaliye/Yevmiye akislarina DOKUNULMADI.
-- current_counter, mevcut kayit sayisindan baslatilir (kesintisiz devam icin - gecmis
-- kodlarin gercek son sirasi format degisikligi nedeniyle tam olarak kurtarilamaz, ama
-- monoton/tekil garanti bozulmaz cunku UNIQUE index'ler zaten her iki sistemde de vardi).
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'PRODUCT_STOCK_CODE', 'Stok Karti Kodu', 'URN-{YYYY}', '-', 6, COALESCE((SELECT COUNT(*) FROM products), 0), false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'PRODUCT_STOCK_CODE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'PRODUCT_BARCODE', 'Urun Barkodu (EAN-13)', '27', '', 10, 0, false, true
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'PRODUCT_BARCODE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'SALES_INVOICE', 'Satis Faturasi', 'FAT-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'SALES_INVOICE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'PURCHASE_INVOICE', 'Satin Alma Faturasi', 'AFAT-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'PURCHASE_INVOICE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'SALES_DELIVERY_NOTE', 'Satis Irsaliyesi', 'IRS-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'SALES_DELIVERY_NOTE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'PURCHASE_DELIVERY_NOTE', 'Satin Alma Irsaliyesi', 'GIRS-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'PURCHASE_DELIVERY_NOTE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'JOURNAL_ENTRY', 'Yevmiye Fisi', 'YEV-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'JOURNAL_ENTRY');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'CUSTOMER_CODE', 'Musteri Kodu', 'MUS-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'CUSTOMER_CODE');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'SUPPLIER_CODE', 'Tedarikci Kodu', 'TED-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'SUPPLIER_CODE');

-- =====================================================================
-- B. categories.code - Numaratör {CATEGORY_CODE} dinamik tokeni icin (bkz. GÖREV bölüm 1).
-- =====================================================================
ALTER TABLE categories ADD COLUMN code VARCHAR(20);

-- =====================================================================
-- C. product_barcodes - bkz. GÖREV bölüm 2-3. Eski tekil products.barcode (V19) yerini alir.
-- =====================================================================
CREATE TABLE product_barcodes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    barcode VARCHAR(50) NOT NULL,
    source_type VARCHAR(20) NOT NULL DEFAULT 'MANUAL',
    description VARCHAR(100),
    is_primary BOOLEAN NOT NULL DEFAULT false,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX ix_product_barcodes_product ON product_barcodes(company_id, product_id) WHERE is_deleted = false;
-- bkz. GÖREV bölüm 3.1 (Çakışma Kontrolü) - onBlur/upsert'teki uygulama-seviyesi kontrolun
-- YANINDA, DB seviyesinde de ayni barkodun iki farkli urune eslenmesi kesin olarak engellenir.
CREATE UNIQUE INDEX ux_product_barcodes_company_barcode ON product_barcodes(company_id, barcode) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_product_barcodes_single_primary ON product_barcodes(company_id, product_id) WHERE is_primary = true AND is_deleted = false;

-- Mevcut tekil barkod degerleri (varsa) kayipsiz tasinir - eski girisler elle girildigi
-- icin MANUAL/birincil olarak siniflandirilir (numaratörden uretilmedikleri icin SYSTEM degil).
INSERT INTO product_barcodes (company_id, product_id, barcode, source_type, description, is_primary, is_deleted, created_at, updated_at)
SELECT company_id, id, barcode, 'MANUAL', 'Eski Barkod', true, false, now(), now()
FROM products
WHERE barcode IS NOT NULL AND trim(barcode) <> '';

DROP INDEX IF EXISTS ux_products_company_barcode;
ALTER TABLE products DROP COLUMN barcode;

-- field_definitions: eski tekil "Barkod (EAN/UPC)" alani artik anlamli degil (barkod bundan
-- boyle yapisal bir dizi/bolum, tekil field_definitions satiriyla temsil edilemez) - is_active=false,
-- is_locked=true (V11'deki AYNI "artik Kurulum'dan geri acilamaz" deseni).
UPDATE field_definitions
SET is_active = false, is_locked = true, updated_at = now()
WHERE screen_key = 'inventory.products.form' AND field_key = 'barcode';
