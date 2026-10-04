-- bkz. docs/VITRIN_TASARIM_BELGESI.md §4 (ekran 2-3) - Faz S / S2c. Vitrin ürünleri (ürün x vitrin), vitrin kategorileri (menü ağacı)
-- ve içerik sayfaları (zorunlu hukuki sayfalar + serbest sayfalar). Metin alanları DÜZ METİNdir; vitrin kaçışlayarak basar.
CREATE TABLE storefront_categories (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    parent_id BIGINT REFERENCES storefront_categories(id),
    name VARCHAR(150) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_storefront_categories_parent CHECK (parent_id IS NULL OR parent_id <> id)
);
CREATE UNIQUE INDEX ux_storefront_categories_slug ON storefront_categories (storefront_id, lower(slug));
CREATE INDEX ix_storefront_categories_company ON storefront_categories (company_id, storefront_id);

CREATE TABLE storefront_products (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    category_id BIGINT REFERENCES storefront_categories(id),
    slug VARCHAR(100) NOT NULL,
    display_name VARCHAR(250) NOT NULL,
    short_description VARCHAR(500),
    description TEXT,
    seo_title VARCHAR(70),
    seo_description VARCHAR(160),
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_published BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ux_storefront_products_product UNIQUE (storefront_id, product_id)
);
CREATE UNIQUE INDEX ux_storefront_products_slug ON storefront_products (storefront_id, lower(slug));
CREATE INDEX ix_storefront_products_company ON storefront_products (company_id, storefront_id, is_published);

CREATE TABLE storefront_pages (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    page_type VARCHAR(30) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT,
    is_published BOOLEAN NOT NULL DEFAULT FALSE,
    show_in_footer BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_required BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_storefront_pages_type CHECK (page_type IN ('LEGAL_PRIVACY', 'LEGAL_DISTANCE_SALES', 'LEGAL_RETURNS',
        'LEGAL_COOKIES', 'LEGAL_TERMS', 'ABOUT', 'CONTACT', 'FAQ', 'CUSTOM'))
);
CREATE UNIQUE INDEX ux_storefront_pages_slug ON storefront_pages (storefront_id, lower(slug));
CREATE INDEX ix_storefront_pages_company ON storefront_pages (company_id, storefront_id);
