-- bkz. Faz S / S13. Harici arama motoru (Typesense) indeks durumu: her vitrin ürününün son indekslenen içerik özeti. Senkron işi özeti hesaplanan güncel özetle karşılaştırıp
-- yalnız değişeni gönderir; yayından kalkan/silinen ürün indeksten silinir. Arama motoru PostgreSQL iken bu tablo kullanılmaz.
CREATE TABLE store_search_index_state (
    storefront_product_id BIGINT PRIMARY KEY REFERENCES storefront_products(id) ON DELETE CASCADE,
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    content_hash VARCHAR(32) NOT NULL,
    indexed_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_store_search_state_storefront ON store_search_index_state (storefront_id);
