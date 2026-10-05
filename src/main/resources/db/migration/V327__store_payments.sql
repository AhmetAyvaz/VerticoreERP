-- bkz. docs/VITRIN_TASARIM_BELGESI.md §6.1 - Faz S / S5c. Vitrin ödeme işlem defteri (iyzico Checkout Form). Ödeme BAŞLATILDIĞI anda fiyat/teslimat bağlamı (request_json)
-- kilitlenir; kanal siparişi ödeme başarıyla alındıktan sonra bu bağlamdan açılır. Kart verisi ve TCKN hiçbir yerde saklanmaz (yalnız iyzico'ya gider).
CREATE TABLE store_payments (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id),
    idempotency_key VARCHAR(64) NOT NULL,
    provider VARCHAR(20) NOT NULL DEFAULT 'IYZICO',
    status VARCHAR(12) NOT NULL DEFAULT 'INITIATED',
    conversation_id VARCHAR(64) NOT NULL,
    provider_token VARCHAR(200),
    payment_page_url VARCHAR(500),
    provider_payment_id VARCHAR(100),
    amount NUMERIC(18,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    request_json TEXT NOT NULL,
    channel_order_id BIGINT REFERENCES channel_orders(id),
    error_message VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_store_payments_status CHECK (status IN ('INITIATED', 'SUCCESS', 'VERIFYING', 'FAILED')),
    CONSTRAINT ck_store_payments_amount CHECK (amount > 0)
);
CREATE UNIQUE INDEX ux_store_payments_key ON store_payments (storefront_id, account_id, idempotency_key);
CREATE UNIQUE INDEX ux_store_payments_conversation ON store_payments (conversation_id);
CREATE UNIQUE INDEX ux_store_payments_token ON store_payments (provider_token) WHERE provider_token IS NOT NULL;
CREATE INDEX ix_store_payments_account ON store_payments (account_id, created_at DESC);
