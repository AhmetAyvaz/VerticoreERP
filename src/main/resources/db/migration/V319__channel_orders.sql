-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 15) - Faz S / S2d. Kanal Siparişleri: vitrin (B2B/B2C) ve pazaryeri siparişlerinin
-- ERP satış siparişinden ÖNCEKİ ara kaydı + durum makinesi + durum geçmişi. ERP siparişi ödeme/onay anında bu kayıttan üretilir (S4/S5).
CREATE TABLE channel_orders (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT REFERENCES storefronts(id),
    source_channel VARCHAR(20) NOT NULL,
    channel_order_no VARCHAR(50) NOT NULL,
    external_ref VARCHAR(100),
    customer_id BIGINT,
    status VARCHAR(20) NOT NULL DEFAULT 'RECEIVED',
    status_reason VARCHAR(500),
    status_changed_at TIMESTAMP NOT NULL DEFAULT now(),
    is_test BOOLEAN NOT NULL DEFAULT FALSE,
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    net_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    vat_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    shipping_fee NUMERIC(18,2) NOT NULL DEFAULT 0,
    grand_total NUMERIC(18,2) NOT NULL DEFAULT 0,
    payment_method VARCHAR(20),
    payment_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
    payment_reference VARCHAR(100),
    payload TEXT,
    sales_order_id BIGINT,
    error_message VARCHAR(1000),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_channel_orders_channel CHECK (source_channel IN ('B2B', 'B2C', 'MARKETPLACE')),
    CONSTRAINT ck_channel_orders_status CHECK (status IN ('RECEIVED', 'PAYMENT_PENDING', 'PAYMENT_VERIFYING', 'STOCK_WAITING',
        'PROCESSED', 'ERROR', 'CANCELLED')),
    CONSTRAINT ck_channel_orders_payment_status CHECK (payment_status IN ('NONE', 'PENDING', 'VERIFYING', 'PAID', 'FAILED', 'REFUNDED')),
    CONSTRAINT ck_channel_orders_payment_method CHECK (payment_method IS NULL OR payment_method IN
        ('CREDIT_CARD', 'BANK_TRANSFER', 'COD', 'ON_ACCOUNT', 'CHEQUE_NOTE')),
    CONSTRAINT ck_channel_orders_totals CHECK (net_total >= 0 AND vat_total >= 0 AND shipping_fee >= 0 AND grand_total >= 0)
);
CREATE UNIQUE INDEX ux_channel_orders_no ON channel_orders (company_id, channel_order_no);
CREATE UNIQUE INDEX ux_channel_orders_external ON channel_orders (company_id, source_channel, external_ref) WHERE external_ref IS NOT NULL;
CREATE INDEX ix_channel_orders_status ON channel_orders (company_id, status, created_at DESC);

CREATE TABLE channel_order_events (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    channel_order_id BIGINT NOT NULL REFERENCES channel_orders(id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500),
    actor_user_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_channel_order_events_order ON channel_order_events (channel_order_id, id);
