-- bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK ANALİZ &
-- RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt bölüm 2, kural 2 (Değiştirilemezlik/Immutability):
-- "stock_movements tablosuna yapılan bir INSERT işleminden sonra, o satır üzerinde KESİNLİKLE
-- UPDATE veya DELETE sorgusu çalıştırılamaz."
--
-- Java katmanında (StockMovementService/StockMovementRepository) zaten hiçbir UPDATE/DELETE
-- çağrısı YOK (grep ile doğrulandı - yalnızca `save()` ile YENİ satır eklenir); bu trigger o
-- garantiyi DB seviyesinde, tek noktadan, ileride yanlışlıkla eklenebilecek bir UPDATE/DELETE
-- çağrısına karşı da KALICI olarak zorunlu kılar. Saf katkı (additive) bir güvenlik ağıdır -
-- mevcut hiçbir akışı ETKİLEMEZ (hiçbiri zaten bu sorguları çalıştırmıyor).
CREATE OR REPLACE FUNCTION prevent_stock_movements_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements degistirilemez (immutable): UPDATE/DELETE yasak - yalnizca zit yonlu bir "ters kayit" (offsetting entry) INSERT edilebilir. id=%',
        COALESCE(OLD.id, NEW.id);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stock_movements_prevent_mutation
    BEFORE UPDATE OR DELETE ON stock_movements
    FOR EACH ROW
    EXECUTE FUNCTION prevent_stock_movements_mutation();
