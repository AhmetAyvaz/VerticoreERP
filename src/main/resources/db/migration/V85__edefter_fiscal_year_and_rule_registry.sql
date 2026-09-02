-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - e-Defter Management Engine.
--
-- Bu migration:
--   1. fiscal_years'a e-Defter alanlarını ekler (hepsi nullable/defaultlu -
--      mevcut Mali Yıl akışları etkilenmez, ddl-auto:validate yeşil kalır).
--   2. edefter_rule_versions - versiyonlu teknik/deadline kural kaydı (spec §36,
--      §64, §67). GİB'in güncel değerleri (dosya boyutu, deadline formülü,
--      saklama süresi, upload artifact seti, XSD/Schematron sürümü) BURADAN
--      okunur - kod içinde HARD-CODE EDİLMEZ. Seed edilen satırların
--      source_reference'ı "PENDING_VERIFICATION" - gerçek GİB değerleri
--      doğrulandığında yeni version satırı eklenir (effective_from/to ile).
-- =====================================================================

ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS year INT;
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS edefter_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS edefter_start_date DATE;
-- MONTHLY | TAX_PERIOD_BASED  (spec §3.2 - e-Defter dönemi DAİMA aylıktır; bu yalnızca
-- beratların GİB'e hangi yasal takvim tercihiyle yükleneceğidir). QUARTERLY YOKTUR.
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS upload_preference VARCHAR(20);
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS preference_effective_date DATE;
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS preference_locked_at TIMESTAMP;
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS preference_rule_version VARCHAR(20);
-- LOCAL_QUALIFIED | LOCAL_MALI_MUHUR | CLOUD_HSM | INTEGRATOR  (spec §25)
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS signature_method VARCHAR(30);
ALTER TABLE fiscal_years ADD COLUMN IF NOT EXISTS technical_rule_version VARCHAR(20);

-- Geriye dönük: mevcut satırların year'ını başlangıç tarihinden türet.
UPDATE fiscal_years SET year = EXTRACT(YEAR FROM start_date)::int WHERE year IS NULL;

-- ---------------------------------------------------------------------
-- edefter_rule_versions (spec §36/§64/§67) - versiyonlu kural sağlayıcı.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_rule_versions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT,                       -- NULL = tüm şirketler için geçerli global kural
    rule_code VARCHAR(60) NOT NULL,          -- MAX_FILE_SIZE_BYTES | MAX_RECORD_COUNT | DEADLINE_FORMULA | RETENTION_YEARS | SUBMITTABLE_ARTIFACTS | XSD_VERSION | SCHEMATRON_VERSION | PREFERENCE_CHANGE_WINDOW ...
    version VARCHAR(20) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,                       -- NULL = hâlâ geçerli
    value_json JSONB NOT NULL,               -- kuralın değeri (skaler ya da yapı)
    source_reference VARCHAR(500) NOT NULL,  -- hangi GİB kılavuzu/duyurusu/sürümünden alındı; doğrulanmamışsa "PENDING_VERIFICATION"
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uq_edefter_rule_versions UNIQUE (company_id, rule_code, version)
);
CREATE INDEX IF NOT EXISTS ix_edefter_rule_versions_lookup
    ON edefter_rule_versions (rule_code, effective_from, effective_to);

-- İskelet global kurallar - DEĞERLER DOĞRULANMAMIŞTIR (source_reference = PENDING_VERIFICATION).
-- Kod bu satırları okur ama "GİB uyumlu" iddiasında bulunmaz (spec §1.2).
INSERT INTO edefter_rule_versions (company_id, rule_code, version, effective_from, value_json, source_reference)
VALUES
    (NULL, 'MAX_FILE_SIZE_BYTES',       'v0-draft', DATE '2000-01-01', '{"value": 209715200}',                 'PENDING_VERIFICATION - GİB e-Defter teknik kılavuzundan doğrulanacak (spec §36).'),
    (NULL, 'MAX_RECORD_COUNT',          'v0-draft', DATE '2000-01-01', '{"value": null}',                       'PENDING_VERIFICATION'),
    (NULL, 'RETENTION_YEARS',           'v0-draft', DATE '2000-01-01', '{"value": 10}',                         'PENDING_VERIFICATION - yasal saklama süresi (spec §42).'),
    (NULL, 'SUBMITTABLE_ARTIFACTS',     'v0-draft', DATE '2000-01-01', '{"journal": ["JOURNAL_BERAT"], "generalLedger": ["GENERAL_LEDGER_BERAT"]}', 'PENDING_VERIFICATION - 2025+ GİB upload modeli (spec §21) doğrulanacak.'),
    (NULL, 'XSD_VERSION',               'v0-draft', DATE '2000-01-01', '{"value": "UNKNOWN"}',                   'PENDING_VERIFICATION - gerçek XSD dosyaları sağlanana kadar schema validation best-effort (spec §18/§19).'),
    (NULL, 'SCHEMATRON_VERSION',        'v0-draft', DATE '2000-01-01', '{"value": "UNKNOWN"}',                   'PENDING_VERIFICATION'),
    (NULL, 'PREFERENCE_CHANGE_WINDOW',  'v0-draft', DATE '2000-01-01', '{"allowedUntilMonth": 1, "allowedUntilDay": 31}', 'PENDING_VERIFICATION - tercih değişikliği penceresi (spec §3.3).'),
    (NULL, 'DEADLINE_FORMULA',          'v0-draft', DATE '2000-01-01', '{"type": "MONTH_PLUS_N", "monthsAfter": 3, "dayOfMonth": "LAST"}', 'PENDING_VERIFICATION - berat yükleme son tarihi mükellef tipi + tercihe göre (spec §65). GERÇEK formül değil, iskelet.')
ON CONFLICT (company_id, rule_code, version) DO NOTHING;
