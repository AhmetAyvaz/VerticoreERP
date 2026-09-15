-- bkz. UI/UX Yeniden Tasarım Paketi madde 13 - Depo Lokasyon Listesi: her lokasyon otomatik
-- benzersiz bir barkod alır ("210" ön-ekli + MOD10 kontrol hanesi - ProductController'ın ürün
-- EAN-13 desenindeki "200" ön-ekinden GÖRSEL olarak ayrışsın diye). `barcode` aktif/taranan
-- değerdir; `generated_barcode` sistemin ürettiği değerin DEĞİŞMEZ kopyasıdır - kullanıcı kendi
-- barkodunu girip is_system_barcode'u kapatsa bile sistem barkodu kaybolmaz, "geri dönülebilir".
ALTER TABLE warehouse_locations ADD COLUMN barcode VARCHAR(20);
ALTER TABLE warehouse_locations ADD COLUMN generated_barcode VARCHAR(20);
ALTER TABLE warehouse_locations ADD COLUMN is_system_barcode BOOLEAN NOT NULL DEFAULT TRUE;

-- Mevcut (bu migrasyondan önce oluşturulmuş) satırları geriye dönük doldur - Java
-- ProductController#autoEan13Barcode ile AYNI MOD10 algoritması (bkz. WarehouseLocationService).
DO $$
DECLARE
    rec RECORD;
    base TEXT;
    chk_sum INT;
    i INT;
    d INT;
    chk INT;
    full_barcode TEXT;
BEGIN
    FOR rec IN SELECT id FROM warehouse_locations WHERE barcode IS NULL LOOP
        base := '210' || lpad((rec.id % 1000000000)::text, 9, '0');
        chk_sum := 0;
        FOR i IN 1..12 LOOP
            d := substring(base FROM i FOR 1)::int;
            IF (i - 1) % 2 = 0 THEN
                chk_sum := chk_sum + d;
            ELSE
                chk_sum := chk_sum + d * 3;
            END IF;
        END LOOP;
        chk := (10 - (chk_sum % 10)) % 10;
        full_barcode := base || chk::text;
        UPDATE warehouse_locations
            SET barcode = full_barcode, generated_barcode = full_barcode, is_system_barcode = TRUE
            WHERE id = rec.id;
    END LOOP;
END $$;

CREATE UNIQUE INDEX ux_warehouse_locations_company_barcode
    ON warehouse_locations (company_id, barcode) WHERE barcode IS NOT NULL;
