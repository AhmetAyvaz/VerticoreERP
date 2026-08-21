-- =====================================================================
-- Stok Kartı (Product) ve Depo (Warehouse) modüllerinin genişletilmesi.
-- bkz. PROGRESS.md madde 40 (Tablo UX Refactoring, Stok/Depo Modülleri
-- Yeniden Yapılandırması ve Modern Sidebar Teması görevi, bölüm 3/4).
-- =====================================================================

-- PRODUCTS: Genel (barkod, kategori kodu), Stok (max seviye, varsayılan
-- depo), Fiyatlandırma (para birimi), Birimler (ikincil birim + çarpanı).
ALTER TABLE products
    ADD COLUMN barcode VARCHAR(50),
    ADD COLUMN category_code VARCHAR(50),
    ADD COLUMN max_stock_level DECIMAL(18,3),
    ADD COLUMN default_warehouse_id BIGINT REFERENCES warehouses(id),
    ADD COLUMN currency VARCHAR(10) DEFAULT 'TRY',
    ADD COLUMN secondary_unit VARCHAR(20),
    ADD COLUMN secondary_unit_multiplier DECIMAL(18,6);

COMMENT ON COLUMN products.product_type IS 'TICARI_MAL, HAMMADDE, YARI_MAMUL, MAMUL, HIZMET';

-- bkz. GÖREV bölüm 3.B.4 - aynı Stok Kodu veya Barkod ile ikinci ürün
-- oluşturulması engellenir (DB seviyesinde, soft-delete edilmiş/pasif
-- kayıtlar hariç - is_deleted=false olan aktif kayıtlar arasında).
CREATE UNIQUE INDEX ux_products_company_stock_code ON products(company_id, stock_code) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_products_company_barcode ON products(company_id, barcode) WHERE barcode IS NOT NULL AND is_deleted = false;

-- WAREHOUSES: Depo Kodu, Tip genişletmesi (Hurda/Zayi, Transit/Sevk,
-- Konsinye), Adres + Sorumlu bilgisi, Varsayılan Depo, aktif/silinmiş.
ALTER TABLE warehouses
    ADD COLUMN warehouse_code VARCHAR(50),
    ADD COLUMN address TEXT,
    ADD COLUMN responsible_name VARCHAR(255),
    ADD COLUMN responsible_phone VARCHAR(50),
    ADD COLUMN responsible_email VARCHAR(255),
    ADD COLUMN is_default BOOLEAN DEFAULT false,
    ADD COLUMN is_active BOOLEAN DEFAULT true,
    ADD COLUMN is_deleted BOOLEAN DEFAULT false;

-- bkz. GÖREV bölüm 4.2 - FIXED/VEHICLE kodları (Vehicle/van-sales akışları
-- bu değerlere bağımlı) DEĞİŞMEDİ, yalnızca UI etiketleri güncellendi (bkz.
-- WarehouseListPage.tsx) - TRANSIT/SCRAP/CONSIGNMENT yeni değerler olarak
-- eklendi (VARCHAR(20) mevcut kolon uzunluğu tüm değerlere yetiyor).
COMMENT ON COLUMN warehouses.warehouse_type IS 'FIXED (Ana/Merkez Depo), VEHICLE (Saha/Arac Deposu), TRANSIT (Transit/Sevk Deposu), SCRAP (Hurda/Zayi Deposu), CONSIGNMENT (Konsinye Deposu)';

CREATE UNIQUE INDEX ux_warehouses_company_code ON warehouses(company_id, warehouse_code) WHERE warehouse_code IS NOT NULL AND is_deleted = false;

-- bkz. GÖREV bölüm 4.2 - sistemde yalnızca 1 varsayılan depo olabilir
-- (backend tek transaction içinde uygular - bkz. WarehouseService); DB
-- seviyesinde de kısmi (partial) unique index ile ikinci bir katman
-- savunma olarak garanti altına alınır.
CREATE UNIQUE INDEX ux_warehouses_company_single_default ON warehouses(company_id) WHERE is_default = true AND is_deleted = false;

-- bkz. GÖREV bölüm 3.B.1 - Stok Açılış Fişi ile ilk stok girişi icin yeni
-- hareket tipi (bkz. StockMovementType.java).
COMMENT ON COLUMN stock_movements.movement_type IS 'FATURA_GIRIS, FATURA_CIKIS, MANUEL, TRANSFER, SAYIM, IRSALIYE_GIRIS, IRSALIYE_CIKIS, IRSALIYE_IPTAL, ARAC_YUKLEME, ARAC_SATIS, ARAC_MUTABAKAT_DUZELTME, IADE_GIRIS, IADE_CIKIS, FATURA_IPTAL, ACILIS';

-- field_definitions: "Ürün Tipi" dropdown'ına MAMUL eklendi.
UPDATE field_definitions
SET dropdown_options = 'TICARI_MAL,HAMMADDE,YARI_MAMUL,MAMUL,HIZMET'
WHERE screen_key = 'inventory.products.form' AND field_key = 'product_type';

-- field_definitions: yeni Stok Kartı alanları (bkz. GÖREV bölüm 3.A).
INSERT INTO field_definitions
    (company_id, screen_key, screen_label, field_key, field_label, field_scope, field_type, dropdown_options, is_active, is_required, display_order)
VALUES
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'barcode', 'Barkod (EAN/UPC)', 'HEADER', 'TEXT', NULL, true, false, 20),
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'category_code', 'Kategori/Grup Kodu', 'HEADER', 'TEXT', NULL, true, false, 21),
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'max_stock_level', 'Maksimum Stok Seviyesi', 'HEADER', 'NUMBER', NULL, true, false, 40),
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'default_warehouse_id', 'Varsayilan Depo', 'HEADER', 'DROPDOWN', NULL, true, false, 41),
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'currency', 'Para Birimi', 'HEADER', 'DROPDOWN', 'TRY,USD,EUR,GBP', true, false, 50),
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'secondary_unit', 'Ikincil Birim', 'HEADER', 'TEXT', NULL, true, false, 60),
    (1, 'inventory.products.form', 'Stok/Urun Karti', 'secondary_unit_multiplier', 'Ikincil Birim Carpani', 'HEADER', 'NUMBER', NULL, true, false, 61)
ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;

-- system_parameters: Eksi stoğa satış izni (bkz. GÖREV bölüm 3.B.2) -
-- INV_ALLOW_NEGATIVE_STOCK zaten V6'da mevcut (ALLOW/WARN_AND_ALLOW/BLOCK),
-- SalesInvoiceService artik bu parametreyi dogru okuyor (bkz. madde 40) -
-- ayrica yeni bir parametre eklemeye gerek yok.

-- system_parameters: Depo hareketi olan depo silinmek istendiğinde (bkz.
-- GÖREV bölüm 4.3 - "içinde stok/hareket olan depo silinemez").
INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic)
VALUES
    (1, 'INV_WAREHOUSE_DELETE_WITH_MOVEMENT_ACTION', 'WARN_AND_ALLOW', 'ENUM', 'INVENTORY', 'Stok hareketi olan depo silinmek istendiginde: BLOCK, WARN_AND_ALLOW, ALLOW', true)
ON CONFLICT DO NOTHING;
