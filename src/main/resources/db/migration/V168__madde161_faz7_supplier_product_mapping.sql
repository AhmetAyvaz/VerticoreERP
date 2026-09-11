-- bkz. PROGRESS madde 161 FAZ 7 (Satın Alma Belge Eşleştirme Motoru — tedarikçi-ürün eşleştirme
-- hafızası, kullanıcının yapıştırdığı analiz dökümanının BR-04'ü). Tedarikçinin e-faturasındaki
-- ürün adı ile bizim iç SKU'muz arasında, kullanıcı bir kez manuel eşleştirdiğinde öğrenilen ve
-- sonraki gelen e-belgelerde otomatik uygulanan kalıcı eşleştirme. InboundEDocumentService
-- #resolveProductId GTIN/satıcı-alıcı kodu eşleşmesi BAŞARISIZ olursa buraya bakar.
CREATE TABLE supplier_product_mappings (
    id                     BIGSERIAL PRIMARY KEY,
    company_id             BIGINT NOT NULL REFERENCES companies (id),
    supplier_id            BIGINT NOT NULL REFERENCES suppliers (id),
    supplier_product_name  VARCHAR(300) NOT NULL,
    product_id             BIGINT NOT NULL REFERENCES products (id),
    created_by             BIGINT REFERENCES users (id),
    created_at             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by             BIGINT REFERENCES users (id),
    updated_at             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Aynı tedarikçinin aynı ürün adı için TEK bir güncel eşleştirmesi olur (upsert - değiştirilebilir,
-- silinmez; kullanıcı yanlış eşleştirmeyi düzeltirse üzerine yazılır, denetim izi audit_logs'ta).
CREATE UNIQUE INDEX ux_supplier_product_mapping
    ON supplier_product_mappings (company_id, supplier_id, LOWER(supplier_product_name));

CREATE INDEX idx_supplier_product_mapping_supplier
    ON supplier_product_mappings (company_id, supplier_id);
