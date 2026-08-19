-- =====================================================================
-- [YENI - Faz 1 ek gorev 14] Webhook Altyapisi (bkz. serp-spec.md SS12).
-- SS13'te tanimli degildi; INVOICE_CREATED, STOCK_LOW, DELIVERY_NOTE_
-- OVERDUE, CHECK_DUE_SOON, RETURN_APPROVED olaylarinda hangi sirketin
-- hangi hedef URL'e JSON payload gonderecegini tutar.
-- =====================================================================
CREATE TABLE webhook_subscriptions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT REFERENCES companies(id),
    event_type VARCHAR(50) NOT NULL, -- INVOICE_CREATED, STOCK_LOW, DELIVERY_NOTE_OVERDUE, CHECK_DUE_SOON, RETURN_APPROVED
    target_url VARCHAR(500) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_webhook_subscriptions_lookup ON webhook_subscriptions(company_id, event_type) WHERE is_active = true;
