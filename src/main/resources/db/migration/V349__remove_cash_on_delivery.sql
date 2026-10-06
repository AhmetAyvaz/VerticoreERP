-- bkz. PROGRESS.md Faz T / T2 - kapıda ödeme (COD) kaldırıldı: para vitrinde alınır. Ücret/üst tutar ayarı ve kargo tahsilat mutabakatı kolonları düşer.
-- Eski siparişlerdeki payment_method = 'COD' değeri geçmiş kayıt olarak kalır.
ALTER TABLE storefronts DROP CONSTRAINT ck_storefronts_shipping;
ALTER TABLE storefronts DROP COLUMN cod_fee;
ALTER TABLE storefronts DROP COLUMN cod_max_amount;
ALTER TABLE storefronts ADD CONSTRAINT ck_storefronts_shipping CHECK (free_shipping_threshold IS NULL OR free_shipping_threshold >= 0);
DROP INDEX IF EXISTS ix_store_shipments_cod;
ALTER TABLE store_shipments DROP COLUMN cod_amount;
ALTER TABLE store_shipments DROP COLUMN cod_collected_at;
ALTER TABLE store_shipments DROP COLUMN cod_reference;
