-- P1: paket tanımları, şirket bazlı ekran istisnaları ve yetki değişiklik günlüğü.
CREATE TABLE IF NOT EXISTS plans (
    code        VARCHAR(30)  PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    modules     VARCHAR(255) NOT NULL,   -- virgülle ayrılmış modül anahtarları
    sort_order  INT          NOT NULL DEFAULT 0
);

INSERT INTO plans (code, name, description, modules, sort_order) VALUES
    ('TEMEL', 'Temel', 'Satış, satın alma, stok ve finans', 'SALES,PURCHASE,INVENTORY,FINANCE', 1),
    ('PROFESYONEL', 'Profesyonel', 'Temel + muhasebe, fiyatlandırma ve depo yönetimi', 'SALES,PURCHASE,INVENTORY,FINANCE,ACCOUNTING,PRICING,WMS', 2),
    ('KURUMSAL', 'Kurumsal', 'Tüm modüller (e-Defter ve İK dahil)', 'SALES,PURCHASE,INVENTORY,FINANCE,ACCOUNTING,PRICING,WMS,EDEFTER,HR', 3)
ON CONFLICT (code) DO NOTHING;

-- Şirkete özel ekran istisnası: satır yoksa ekran, modülü açıksa açıktır.
CREATE TABLE IF NOT EXISTS company_screen_entitlements (
    company_id BIGINT      NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    page_key   VARCHAR(80) NOT NULL,     -- PermissionCatalog sayfa anahtarı (ör. SALES.INVOICES)
    enabled    BOOLEAN     NOT NULL,
    PRIMARY KEY (company_id, page_key)
);

CREATE TABLE IF NOT EXISTS entitlement_change_log (
    id         BIGSERIAL PRIMARY KEY,
    company_id BIGINT       NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    kind       VARCHAR(20)  NOT NULL,    -- PLAN, MODULE, SCREEN
    target     VARCHAR(80)  NOT NULL,
    old_value  VARCHAR(80),
    new_value  VARCHAR(80),
    changed_by BIGINT,
    changed_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_entitlement_change_log_company ON entitlement_change_log (company_id, changed_at DESC);
