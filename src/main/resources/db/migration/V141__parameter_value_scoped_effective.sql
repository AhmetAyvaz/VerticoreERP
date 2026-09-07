-- bkz. test.md FP-01 / §14 - Dinamik Parametre Motoru FAZ 2. Kapsam-hiyerarşili + tarih-etkili
-- parametre değerleri. system_parameters (COMPANY-scope, tarih-siz düz değer) DEĞİŞMEZ; bu tablo
-- COMPANY (tarihli) + BRANCH..DOCUMENT kapsamlarını taşır. GLOBAL kapsam = katalog varsayılanı
-- (tabloda satır yok - company_id NOT NULL). payroll_parameter_versions FAZ 3'te birleştirilecek.

CREATE TABLE parameter_value (
    id          BIGSERIAL PRIMARY KEY,
    company_id  BIGINT      NOT NULL,
    param_key   VARCHAR(100) NOT NULL,
    scope_type  VARCHAR(15) NOT NULL,       -- COMPANY|BRANCH|WAREHOUSE|DEPARTMENT|CUSTOMER|PRODUCT|DOCUMENT
    scope_id    BIGINT,                      -- NULL yalnız scope_type=COMPANY iken; diğerlerinde hedef kimliği
    param_value TEXT        NOT NULL,
    valid_from  DATE        NOT NULL DEFAULT CURRENT_DATE,
    valid_to    DATE,                        -- NULL = açık uçlu; yeni versiyon/kapatma set eder (silme YOK)
    note        VARCHAR(300),
    created_by  BIGINT,
    created_at  TIMESTAMP   NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMP,
    version     BIGINT      NOT NULL DEFAULT 0
);

CREATE INDEX ix_parameter_value_lookup ON parameter_value (company_id, param_key, valid_from);

-- Aynı (şirket, key, kapsam, başlangıç tarihi) için tek satır (COALESCE ile COMPANY scope_id=NULL dahil).
CREATE UNIQUE INDEX ux_parameter_value_slice
    ON parameter_value (company_id, param_key, scope_type, COALESCE(scope_id, -1), valid_from);

-- bkz. PROGRESS madde 135 - warehouses.allow_negative_stock (depo-bazlı INV_ALLOW_NEGATIVE_STOCK
-- ezmesi) tek kod yoluna taşınır: mevcut non-null değerler WAREHOUSE-scope parameter_value satırına
-- kopyalanır. Kolon FAZ 3'te düşürülür (o zamana kadar yeni kod okumaz).
INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, note)
SELECT w.company_id, 'INV_ALLOW_NEGATIVE_STOCK', 'WAREHOUSE', w.id, w.allow_negative_stock,
       DATE '2000-01-01', 'V141: warehouses.allow_negative_stock kolonundan taşındı'
FROM warehouses w
WHERE w.allow_negative_stock IS NOT NULL AND w.allow_negative_stock <> '';
