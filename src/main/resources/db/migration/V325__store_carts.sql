-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S5a. Vitrin sepeti: üye hesabında saklanır (misafir sepeti yok), fiyat ve stok HER OKUMADA sunucuda yeniden
-- hesaplanır (sepet satırında fiyat saklanmaz). Saklama süresi vitrin ayarıdır (cart_retention_days); süresi dolan sepet boş sayılır.
CREATE TABLE store_carts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    expires_at TIMESTAMP NOT NULL,
    CONSTRAINT ux_store_carts_account UNIQUE (storefront_id, account_id)
);

CREATE TABLE store_cart_items (
    id BIGSERIAL PRIMARY KEY,
    cart_id BIGINT NOT NULL REFERENCES store_carts(id) ON DELETE CASCADE,
    storefront_product_id BIGINT NOT NULL REFERENCES storefront_products(id),
    quantity NUMERIC(18,3) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ux_store_cart_items UNIQUE (cart_id, storefront_product_id),
    CONSTRAINT ck_store_cart_items_qty CHECK (quantity > 0 AND quantity <= 100000)
);
