-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8c. Bayi teklif talebi: sepetten "Teklif İste" → kurum ERP teklifi hazırlar → bayi kabul/ret/karşı teklif (pazarlık mesajları).
-- Fiyat ve teklif ERP satış teklifindedir (tek gerçek kaynak); bu tablolar yalnız talep + pazarlık kaydıdır.
CREATE TABLE store_quotes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id),
    customer_id BIGINT NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'REQUESTED',
    note VARCHAR(1000),
    lines_json TEXT NOT NULL,
    sales_offer_id BIGINT,
    sales_order_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_store_quotes_status CHECK (status IN ('REQUESTED', 'OFFERED', 'COUNTERED', 'ACCEPTED', 'REJECTED'))
);
CREATE INDEX ix_store_quotes_customer ON store_quotes (company_id, customer_id, id DESC);
CREATE INDEX ix_store_quotes_status ON store_quotes (company_id, status);

CREATE TABLE store_quote_messages (
    id BIGSERIAL PRIMARY KEY,
    quote_id BIGINT NOT NULL REFERENCES store_quotes(id) ON DELETE CASCADE,
    author VARCHAR(10) NOT NULL,
    body VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_store_quote_messages_author CHECK (author IN ('DEALER', 'STAFF'))
);
CREATE INDEX ix_store_quote_messages_quote ON store_quote_messages (quote_id, id);
