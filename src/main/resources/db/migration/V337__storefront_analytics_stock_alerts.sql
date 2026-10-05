-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.3 / §5.1 - Faz S / S9b. Analitik kimlikleri (GA4/GTM/Meta Pixel; çerez onayından sonra yüklenir, ödeme sayfasında yüklenmez) ve "stok gelince haber ver".
ALTER TABLE storefronts ADD COLUMN ga4_id VARCHAR(30);
ALTER TABLE storefronts ADD COLUMN gtm_id VARCHAR(30);
ALTER TABLE storefronts ADD COLUMN pixel_id VARCHAR(30);

CREATE TABLE store_stock_alerts (
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    storefront_product_id BIGINT NOT NULL REFERENCES storefront_products(id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (account_id, storefront_product_id)
);
