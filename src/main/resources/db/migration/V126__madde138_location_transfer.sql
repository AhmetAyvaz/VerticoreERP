-- bkz. PROGRESS madde 138 - Depo İçi Lokasyon Transferi (LOCATION_TRANSFER) fiş türü.
-- Stok fişi kalemine kaynak/hedef adresli-depo lokasyonu eklenir. LOCATION_TRANSFER onayında
-- genel depo stoğu + stock_movements + yevmiye ETKİLENMEZ; yalnızca stock_by_location bakiyeleri
-- kaynak lokasyondan hedef lokasyona taşınır.

ALTER TABLE stock_voucher_items ADD COLUMN IF NOT EXISTS source_location_id BIGINT;
ALTER TABLE stock_voucher_items ADD COLUMN IF NOT EXISTS target_location_id BIGINT;

-- warehouse_locations.location_type VARCHAR(15) - CABINET / DRAWER için DDL gerekmez (mevcut kapasite yeterli).
-- Fiş numarası: NumeratorObjectType.STOCK_VOUCHER kod tarafında eklendi; numaratör tanımı SEED EDİLMEZ -
-- tür bazlı önek (FIRE-/KNS-/DAT-/DIT-/SAF-/SYF-) DocumentNumberGenerator fallback yoluyla gelir.
