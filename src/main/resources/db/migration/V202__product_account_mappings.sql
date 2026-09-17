-- bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (Ürün/Ürün Kategorisi Bazlı Hesap
-- Eşleştirmesi). account_mapping_rules (Cari, V190) İLE AYNI mimari, tek fark base_code alanı:
-- bir ürün/kategori TEK bir hesabı değil, BİRDEN FAZLA rolü (600 Satış Geliri / 621 STMM Gider /
-- 153 Stok) AYRI AYRI override edebilir - base_code bu rolü taşır (VatRateAccountMapping.base_code
-- İLE AYNI serbest-metin yaklaşımı). dimension_value_id bilinçli olarak FK DEĞİL - Product.id/
-- Category.id aynı id uzayını paylaşabileceğinden dimension_type ile ayırt edilir. Opt-in: seed
-- YOK, boş başlar (tanımlanmamış her ürün/kategori bugünkü KDV-oranı bazlı davranışta kalır).
CREATE TABLE product_account_mappings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    dimension_type VARCHAR(30) NOT NULL,
    dimension_value_id BIGINT NOT NULL,
    base_code VARCHAR(10) NOT NULL,
    target_account_code VARCHAR(20) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_product_account_mappings_dim
    ON product_account_mappings (company_id, dimension_type, dimension_value_id, base_code);
