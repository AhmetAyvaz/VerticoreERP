-- bkz. docs/VITRIN_TASARIM_BELGESI.md §6.6 - Faz S / S10a. Pazaryeri çerçevesi: ürün eşleme (ERP ürünü ↔ pazaryeri ilanı), senkron kuyruğu (fiyat/stok gönderimi; yeniden deneme + geri çekilme).
-- Gerçek sağlayıcı bağlantıları (Trendyol, Hepsiburada...) MarketplaceProvider arayüzünü uygular; kimlik bilgileri Entegrasyon Merkezi'nde (MARKETPLACE kategorisi) şifreli tutulur.
CREATE TABLE marketplace_listings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    provider_code VARCHAR(30) NOT NULL,
    product_id BIGINT NOT NULL REFERENCES products(id),
    external_id VARCHAR(100) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    last_pushed_qty NUMERIC(18,3),
    last_pushed_price NUMERIC(18,2),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ux_marketplace_listing UNIQUE (company_id, provider_code, product_id),
    CONSTRAINT ux_marketplace_external UNIQUE (company_id, provider_code, external_id)
);

CREATE TABLE marketplace_sync_queue (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    listing_id BIGINT NOT NULL REFERENCES marketplace_listings(id) ON DELETE CASCADE,
    kind VARCHAR(10) NOT NULL,
    value NUMERIC(18,3) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP NOT NULL DEFAULT now(),
    last_error VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_marketplace_queue_kind CHECK (kind IN ('STOCK', 'PRICE')),
    CONSTRAINT ck_marketplace_queue_status CHECK (status IN ('PENDING', 'DONE', 'FAILED'))
);
CREATE INDEX ix_marketplace_queue_due ON marketplace_sync_queue (status, next_attempt_at);
