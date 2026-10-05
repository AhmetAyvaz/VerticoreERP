-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1/§5.2 - Faz S / S8a. Üye/bayi favori ürünleri (bayide "sipariş listesi" olarak da kullanılır). Hesap silinince temizlenir.
CREATE TABLE store_favorites (
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    storefront_product_id BIGINT NOT NULL REFERENCES storefront_products(id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (account_id, storefront_product_id)
);
