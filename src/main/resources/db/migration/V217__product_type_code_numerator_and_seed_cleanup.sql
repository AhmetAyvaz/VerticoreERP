-- =====================================================================
-- Urun Tipi: (1) Urun Tipi Kodu artik Numarator'den otomatik uretilir (UT-0001),
-- (2) V77'nin her sirket icin seed ettigi 5 ornek tipin temizlenmesi,
-- (3) urun kartindaki `product_type` alan dogrulamasi sabit listeden Urun Tip
--     Listesi'ne (PRODUCT_TYPE: sentinel'i) tasinir.
--
-- `product_types.code` ayni zamanda `products.product_type` ile eslesen baglanti
-- anahtaridir - bu yuzden mevcut kodlar DEGISTIRILMEZ (yalnizca YENI tipler
-- numaratorden kod alir), boylece mevcut urun kartlari etkilenmez.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Seed tiplerin temizlenmesi. Fiziksel silinmez (soft-delete). Bir urun kartinda
-- KULLANILAN bir seed tip silinmez - urunler tipsiz kalirdi.
-- ---------------------------------------------------------------------
UPDATE product_types pt
SET is_deleted = true, updated_at = now()
WHERE pt.is_deleted = false
  AND pt.code IN ('TICARI_MAL', 'HAMMADDE', 'YARI_MAMUL', 'MAMUL', 'HIZMET')
  AND NOT EXISTS (
        SELECT 1 FROM products p
        WHERE p.company_id = pt.company_id
          AND p.product_type = pt.code
          AND p.is_deleted = false
  );

-- ---------------------------------------------------------------------
-- 2. Urun Tipi Kodu numaratoru (her mevcut sirket icin). Yeni sirketler
-- CompanyProvisioningService#cloneNumerators ile sablon sirketten kopyalar.
-- ---------------------------------------------------------------------
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT c.id, 'PRODUCT_TYPE_CODE', 'Urun Tipi Kodu', 'UT', '-', 4, 0, false, false
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = 'PRODUCT_TYPE_CODE');

-- ---------------------------------------------------------------------
-- 3. Urun kartindaki Urun Tipi alani artik Urun Tip Listesi'ne gore dogrulanir.
-- Eski sabit liste ('TICARI_MAL,HAMMADDE,...') kullanicinin ekledigi tipleri
-- (ve yeni UT-0001 kodlarini) reddediyordu.
-- ---------------------------------------------------------------------
UPDATE field_definitions
SET dropdown_options = 'PRODUCT_TYPE:', updated_at = now()
WHERE screen_key = 'inventory.products.form' AND field_key = 'product_type';
