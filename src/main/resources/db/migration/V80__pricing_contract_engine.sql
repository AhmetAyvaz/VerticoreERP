-- =====================================================================
-- PROGRESS madde 126 - "Pricing & Contract Engine" (Fiyat ve Anlaşma Yönetimi)
-- FAZ 1: DB migration'ları ve modellerin oluşturulması.
--
-- MİMARİ UYARLAMA (spec V2.0 -> VertiCore konvansiyonu, "sıfır mimari sapma"
-- ilkesi = VertiCore'un kendi desenine uy):
--   * PK'ler UUID DEĞİL BIGSERIAL (mevcut 79 migration + tüm entity'ler böyle).
--   * `unit_id (FK -> units.id)` DEĞİL `unit VARCHAR` - bu ERP'de global bir
--     `units` tablosu YOK; birim, ürün kartındaki `unit`/`secondary_unit` +
--     `secondary_unit_multiplier` ile ürün-bazlı yönetilir (bkz. products V*).
--     Birim Dönüşüm Motoru (FAZ 2) bu mevcut modeli kullanır.
--   * `party_id` polimorfik (CUSTOMER -> customers.id, SUPPLIER -> suppliers.id);
--     FK kısıtı yerine uygulama katmanı doğrular (mevcut delivery_notes.party_id
--     ile AYNI desen).
--   * `scope_id` polimorfik (CATEGORY/PRODUCT_GROUP -> categories.id,
--     PRODUCT -> products.id).
-- =====================================================================

-- ------------------------------------------------------------------
-- products: minimum fiyat / marj / kit fiyat stratejisi (spec §6, §4.4)
-- ------------------------------------------------------------------
ALTER TABLE products ADD COLUMN IF NOT EXISTS minimum_sale_price NUMERIC(18,4);
ALTER TABLE products ADD COLUMN IF NOT EXISTS minimum_purchase_price NUMERIC(18,4);
ALTER TABLE products ADD COLUMN IF NOT EXISTS minimum_margin_percent NUMERIC(9,4);
-- HEADER_LEVEL: fiyat ana set ürününe; COMPONENT_LEVEL: alt bileşenlerden toplanır.
ALTER TABLE products ADD COLUMN IF NOT EXISTS kit_pricing_strategy VARCHAR(20) NOT NULL DEFAULT 'HEADER_LEVEL';

-- ------------------------------------------------------------------
-- 1. price_lists (spec §3.1)
-- ------------------------------------------------------------------
CREATE TABLE price_lists (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    code VARCHAR(50) NOT NULL,
    name VARCHAR(200) NOT NULL,
    price_type VARCHAR(10) NOT NULL,            -- SALES | PURCHASE
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    valid_from TIMESTAMP NOT NULL,
    valid_to TIMESTAMP,
    status VARCHAR(15) NOT NULL DEFAULT 'DRAFT', -- DRAFT | ACTIVE | PASSIVE | EXPIRED
    priority INT NOT NULL DEFAULT 10,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_price_lists_company_code ON price_lists (company_id, code) WHERE is_deleted = FALSE;
CREATE INDEX ix_price_lists_company_type_status ON price_lists (company_id, price_type, status);

-- ------------------------------------------------------------------
-- 2. price_list_items (spec §3.2) - miktar kademesi (min/max quantity)
-- ------------------------------------------------------------------
CREATE TABLE price_list_items (
    id BIGSERIAL PRIMARY KEY,
    price_list_id BIGINT NOT NULL REFERENCES price_lists(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    unit VARCHAR(20),                           -- NULL = ürünün ana birimi
    minimum_quantity NUMERIC(18,4) NOT NULL DEFAULT 1,
    maximum_quantity NUMERIC(18,4),             -- NULL = üst sınırsız
    unit_price NUMERIC(18,4) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY'
);
CREATE INDEX ix_price_list_items_list_product ON price_list_items (price_list_id, product_id);

-- ------------------------------------------------------------------
-- 3. commercial_agreements (spec §3.3) - versiyonlama + onay durum makinesi
-- ------------------------------------------------------------------
CREATE TABLE commercial_agreements (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    agreement_no VARCHAR(50) NOT NULL,
    version INT NOT NULL DEFAULT 1,
    party_type VARCHAR(10) NOT NULL,            -- CUSTOMER | SUPPLIER
    party_id BIGINT NOT NULL,                   -- polimorfik (customers.id | suppliers.id)
    price_list_id BIGINT REFERENCES price_lists(id),
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    valid_from TIMESTAMP NOT NULL,
    valid_to TIMESTAMP NOT NULL,
    priority INT NOT NULL DEFAULT 100,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT|PENDING_APPROVAL|ACTIVE|SUSPENDED|EXPIRED|CANCELLED
    notes VARCHAR(1000),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    approved_by BIGINT,
    approved_at TIMESTAMP,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_commercial_agreements_company_no_version
    ON commercial_agreements (company_id, agreement_no, version) WHERE is_deleted = FALSE;
CREATE INDEX ix_commercial_agreements_party ON commercial_agreements (company_id, party_type, party_id, status);

-- ------------------------------------------------------------------
-- 4. commercial_agreement_rules (spec §3.4) - iskonto/fiyat matrisi
-- ------------------------------------------------------------------
CREATE TABLE commercial_agreement_rules (
    id BIGSERIAL PRIMARY KEY,
    agreement_id BIGINT NOT NULL REFERENCES commercial_agreements(id) ON DELETE CASCADE,
    scope_type VARCHAR(15) NOT NULL,            -- ALL_PRODUCTS|CATEGORY|PRODUCT_GROUP|PRODUCT
    scope_id BIGINT,                            -- polimorfik (categories.id | products.id); ALL_PRODUCTS -> NULL
    rule_type VARCHAR(20) NOT NULL,             -- FIXED_PRICE|DISCOUNT_PERCENT|DISCOUNT_AMOUNT|QUANTITY_TIER|PROMOTIONAL_FREE
    minimum_quantity NUMERIC(18,4) NOT NULL DEFAULT 0,
    maximum_quantity NUMERIC(18,4),
    tier_evaluation_scope VARCHAR(15) NOT NULL DEFAULT 'LINE_LEVEL', -- LINE_LEVEL | DOCUMENT_LEVEL
    value NUMERIC(18,4) NOT NULL DEFAULT 0,     -- fiyat veya yüzde
    currency VARCHAR(3),
    calculation_order INT NOT NULL DEFAULT 1,   -- iskonto zinciri uygulama sırası
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE INDEX ix_agreement_rules_agreement ON commercial_agreement_rules (agreement_id, is_active);
CREATE INDEX ix_agreement_rules_scope ON commercial_agreement_rules (scope_type, scope_id);

-- ------------------------------------------------------------------
-- 5. pricing_audit_logs (spec §7) - kırılmaz manuel override iz kaydı
-- ------------------------------------------------------------------
CREATE TABLE pricing_audit_logs (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    document_type VARCHAR(30) NOT NULL,        -- SALES_INVOICE | SALES_ORDER | ...
    document_id BIGINT,
    line_id BIGINT,
    user_id BIGINT,
    original_price NUMERIC(18,4),
    overridden_price NUMERIC(18,4),
    reason VARCHAR(1000),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_pricing_audit_logs_doc ON pricing_audit_logs (company_id, document_type, document_id);
