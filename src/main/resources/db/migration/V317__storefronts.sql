-- bkz. docs/VITRIN_TASARIM_BELGESI.md §4 (ekran 1) - Faz S / S2b. Vitrin kaydı ve ayarları. Şirket başına birden çok vitrin
-- (B2B bayi portalı / B2C mağaza). Alan adı TÜM şirketler arasında tekildir (vitrin, istekteki host'a göre çözülür).
CREATE TABLE storefronts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    code VARCHAR(30) NOT NULL,
    name VARCHAR(150) NOT NULL,
    storefront_type VARCHAR(3) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'DRAFT',
    domain VARCHAR(253),
    warehouse_id BIGINT,
    payment_integration_id BIGINT,
    -- vitrin cari şablonu: vitrinden doğan cari/üyelere önerilen değerler
    customer_group_id BIGINT,
    price_list_id BIGINT,
    payment_term_id BIGINT,
    default_risk_limit NUMERIC(18,2) NOT NULL DEFAULT 0,
    -- görünüm ve davranış ayarları
    show_prices BOOLEAN NOT NULL DEFAULT TRUE,
    stock_display VARCHAR(10) NOT NULL DEFAULT 'STATUS',
    out_of_stock_action VARCHAR(10) NOT NULL DEFAULT 'CLOSE_SALE',
    preorder_lead_days INTEGER,
    vat_display VARCHAR(10) NOT NULL DEFAULT 'INCLUDED',
    order_approval VARCHAR(10) NOT NULL DEFAULT 'AUTO',
    checkout_mode VARCHAR(10) NOT NULL DEFAULT 'ORDER',
    cart_retention_days INTEGER NOT NULL DEFAULT 30,
    -- tema (özel CSS yok)
    logo_data_uri TEXT,
    primary_color VARCHAR(7),
    secondary_color VARCHAR(7),
    font_key VARCHAR(30),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    row_version BIGINT NOT NULL DEFAULT 0,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_storefronts_type CHECK (storefront_type IN ('B2B', 'B2C')),
    CONSTRAINT ck_storefronts_status CHECK (status IN ('DRAFT', 'TEST', 'LIVE', 'SUSPENDED')),
    CONSTRAINT ck_storefronts_stock_display CHECK (stock_display IN ('NONE', 'STATUS', 'QUANTITY')),
    CONSTRAINT ck_storefronts_out_of_stock CHECK (out_of_stock_action IN ('CLOSE_SALE', 'HIDE', 'PREORDER')),
    CONSTRAINT ck_storefronts_vat_display CHECK (vat_display IN ('INCLUDED', 'EXCLUDED')),
    CONSTRAINT ck_storefronts_order_approval CHECK (order_approval IN ('AUTO', 'MANUAL')),
    CONSTRAINT ck_storefronts_checkout_mode CHECK (checkout_mode IN ('ORDER', 'QUOTE')),
    CONSTRAINT ck_storefronts_cart_days CHECK (cart_retention_days BETWEEN 1 AND 365)
);
CREATE UNIQUE INDEX ux_storefronts_company_code ON storefronts (company_id, upper(code)) WHERE is_deleted = FALSE;
CREATE UNIQUE INDEX ux_storefronts_domain ON storefronts (lower(domain)) WHERE domain IS NOT NULL AND is_deleted = FALSE;
CREATE INDEX ix_storefronts_company ON storefronts (company_id);
