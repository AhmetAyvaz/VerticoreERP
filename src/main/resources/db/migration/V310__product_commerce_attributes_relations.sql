-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 1-3) - Faz S / S1a. Ürün özellikleri (vitrin filtresi),
-- varyant grubu (aynı gruptaki stok kartları vitrinde tek sayfada; ayrı varyant modeli YOK) ve ilişkili ürünler.
ALTER TABLE products ADD COLUMN variant_group VARCHAR(100);
CREATE INDEX ix_products_variant_group ON products (company_id, variant_group) WHERE variant_group IS NOT NULL;

CREATE TABLE product_attributes (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    attr_name VARCHAR(100) NOT NULL,
    attr_value VARCHAR(255) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT ux_product_attributes UNIQUE (product_id, attr_name)
);
CREATE INDEX ix_product_attributes_company_name ON product_attributes (company_id, attr_name, attr_value);

CREATE TABLE product_relations (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    related_product_id BIGINT NOT NULL REFERENCES products(id),
    relation_type VARCHAR(20) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT ck_product_relations_type CHECK (relation_type IN ('SIMILAR', 'COMPLEMENTARY', 'UPGRADE', 'GENERAL')),
    CONSTRAINT ck_product_relations_self CHECK (product_id <> related_product_id),
    CONSTRAINT ux_product_relations UNIQUE (product_id, related_product_id, relation_type)
);
CREATE INDEX ix_product_relations_product ON product_relations (company_id, product_id, sort_order);
