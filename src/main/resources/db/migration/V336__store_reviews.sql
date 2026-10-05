-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S9a. Ürün yorumu + puan: yalnız ürünü satın almış hesap yazar (doğrulanmış alıcı), kurum onaylayana kadar yayınlanmaz.
-- Hesap başına ürün başına tek yorum (yeniden yazılırsa tekrar onaya düşer). Hesap silinince yorum silinmez ama yazar adı anonimleşir (görünen ad kayıtta saklanmaz, hesaptan türetilir).
CREATE TABLE store_reviews (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_product_id BIGINT NOT NULL REFERENCES storefront_products(id) ON DELETE CASCADE,
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id),
    rating SMALLINT NOT NULL,
    title VARCHAR(100),
    body VARCHAR(2000) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_store_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_store_reviews_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ux_store_reviews UNIQUE (storefront_product_id, account_id)
);
CREATE INDEX ix_store_reviews_product ON store_reviews (storefront_product_id, status, id DESC);
CREATE INDEX ix_store_reviews_status ON store_reviews (company_id, status);
