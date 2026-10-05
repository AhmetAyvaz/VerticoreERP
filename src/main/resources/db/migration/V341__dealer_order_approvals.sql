-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8f. Bayi içi onay: bayi yöneticisi sipariş veren (ORDERER) kullanıcıya sipariş limiti koyar; limiti aşan sipariş yönetici onayına düşer.
ALTER TABLE storefront_accounts ADD COLUMN order_limit NUMERIC(18,2);
ALTER TABLE storefront_accounts ADD CONSTRAINT ck_storefront_accounts_order_limit CHECK (order_limit IS NULL OR order_limit > 0);

CREATE TABLE store_order_approvals (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    requester_account_id BIGINT NOT NULL REFERENCES storefront_accounts(id),
    customer_id BIGINT NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    request_json TEXT NOT NULL,
    lines_json TEXT NOT NULL,
    total NUMERIC(18,2) NOT NULL,
    decision_note VARCHAR(500),
    decided_by BIGINT,
    channel_order_no VARCHAR(50),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    decided_at TIMESTAMP,
    CONSTRAINT ck_store_order_approvals_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);
CREATE INDEX ix_store_order_approvals_customer ON store_order_approvals (company_id, customer_id, status, id DESC);
