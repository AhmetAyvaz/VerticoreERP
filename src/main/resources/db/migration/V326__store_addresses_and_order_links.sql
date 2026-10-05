-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S5b. Üye adres defteri + kanal siparişinin hesap/teslimat bağı.
-- Adres defteri hesap silinince birlikte silinir (KVKK); siparişe kopyası kanal siparişi payload'ında ve ERP siparişinde kalır.
CREATE TABLE storefront_account_addresses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    title VARCHAR(60) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    city VARCHAR(100) NOT NULL,
    district VARCHAR(100) NOT NULL,
    neighborhood VARCHAR(100),
    address_line VARCHAR(500) NOT NULL,
    postal_code VARCHAR(20),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_store_account_addresses_account ON storefront_account_addresses (account_id);

ALTER TABLE channel_orders ADD COLUMN account_id BIGINT REFERENCES storefront_accounts(id) ON DELETE SET NULL;
ALTER TABLE channel_orders ADD COLUMN delivery_method VARCHAR(20);
ALTER TABLE channel_orders ADD COLUMN price_locked_at TIMESTAMP;
CREATE INDEX ix_channel_orders_account ON channel_orders (account_id, created_at DESC);
