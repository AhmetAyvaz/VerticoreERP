-- bkz. docs/VITRIN_TASARIM_BELGESI.md §6.2 - Faz S / S6b. Vitrin siparişinin gönderisi (kanal siparişi başına tek sevk): firma, takip no, durum + kapıda ödeme tahsilat mutabakatı.
-- Taşıyıcı API bağlantıları (MNG/Geliver) bu kayda yazar; elle/kendi araç gönderisi aynı kaydı kullanır.
CREATE TABLE store_shipments (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    channel_order_id BIGINT NOT NULL REFERENCES channel_orders(id),
    carrier VARCHAR(60) NOT NULL,
    tracking_no VARCHAR(100),
    tracking_url VARCHAR(500),
    status VARCHAR(12) NOT NULL DEFAULT 'SHIPPED',
    shipped_at TIMESTAMP NOT NULL DEFAULT now(),
    delivered_at TIMESTAMP,
    cod_amount NUMERIC(18,2),
    cod_collected_at TIMESTAMP,
    cod_reference VARCHAR(100),
    created_by BIGINT,
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_store_shipments_status CHECK (status IN ('SHIPPED', 'DELIVERED', 'RETURNED')),
    CONSTRAINT ck_store_shipments_cod CHECK (cod_amount IS NULL OR cod_amount > 0)
);
CREATE UNIQUE INDEX ux_store_shipments_order ON store_shipments (channel_order_id);
CREATE INDEX ix_store_shipments_cod ON store_shipments (company_id, status) WHERE cod_amount IS NOT NULL AND cod_collected_at IS NULL;
