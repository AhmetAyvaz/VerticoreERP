-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 / §6.2 - Faz S / S6a. Kargo ücret kuralları: ürün desisi, vitrin başına ücretsiz kargo eşiği, il + desi basamaklı ücret tablosu
-- (az sayıda satır olduğu için vitrin kaydında JSON), kapıda ödeme ek ücreti ve üst tutar sınırı. Ücret tutarları KDV DAHİLDİR.
ALTER TABLE products ADD COLUMN desi NUMERIC(10,2);
ALTER TABLE products ADD CONSTRAINT ck_products_desi CHECK (desi IS NULL OR desi >= 0);
ALTER TABLE storefronts ADD COLUMN free_shipping_threshold NUMERIC(18,2);
ALTER TABLE storefronts ADD COLUMN shipping_rates_json TEXT;
ALTER TABLE storefronts ADD COLUMN cod_fee NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE storefronts ADD COLUMN cod_max_amount NUMERIC(18,2);
ALTER TABLE storefronts ADD CONSTRAINT ck_storefronts_shipping CHECK (
    (free_shipping_threshold IS NULL OR free_shipping_threshold >= 0) AND cod_fee >= 0 AND (cod_max_amount IS NULL OR cod_max_amount > 0));
