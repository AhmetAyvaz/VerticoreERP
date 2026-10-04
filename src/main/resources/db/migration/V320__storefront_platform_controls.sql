-- bkz. docs/VITRIN_TASARIM_BELGESI.md §4 (platform paneli) - Faz S / S2e. Platform ekibi bir şirkete hangi vitrin tiplerini (B2B bayi
-- portalı / B2C mağaza) satılmış olarak tanımlar; satır yokluğu = o tip yok. Bakım modu yalnız platform ekibince değiştirilir.
CREATE TABLE company_storefront_types (
    company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    storefront_type VARCHAR(3) NOT NULL,
    PRIMARY KEY (company_id, storefront_type),
    CONSTRAINT ck_company_storefront_types CHECK (storefront_type IN ('B2B', 'B2C'))
);
ALTER TABLE storefronts ADD COLUMN maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE;
