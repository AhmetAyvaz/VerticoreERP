-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 / §7 - Faz S / S7b. Cayma/iade talebi (mesafeli satış: teslimden itibaren 14 gün). Sipariş başına tek aktif talep.
CREATE TABLE store_return_requests (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    channel_order_id BIGINT NOT NULL REFERENCES channel_orders(id),
    status VARCHAR(12) NOT NULL DEFAULT 'REQUESTED',
    reason VARCHAR(500) NOT NULL,
    decision_note VARCHAR(500),
    requested_at TIMESTAMP NOT NULL DEFAULT now(),
    decided_at TIMESTAMP,
    decided_by BIGINT,
    refunded_at TIMESTAMP,
    CONSTRAINT ck_store_return_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'REFUNDED'))
);
CREATE UNIQUE INDEX ux_store_return_active ON store_return_requests (channel_order_id) WHERE status IN ('REQUESTED', 'APPROVED', 'REFUNDED');
