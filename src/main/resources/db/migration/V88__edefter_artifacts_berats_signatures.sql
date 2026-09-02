-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - Üretilen dosyalar, generation run izi, berat, imza.
--
-- KRİTİK AYRIM (spec §24): SHA-256 = HASH'tir, elektronik imza / Mali Mühür DEĞİLDİR.
-- Hash / Signature / Certificate / Timestamp / GİB Approval AYRI saklanır.
-- =====================================================================

-- ---------------------------------------------------------------------
-- edefter_generation_runs (spec §69-71) - reproducibility zinciri.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_generation_runs (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    run_kind VARCHAR(20) NOT NULL,          -- XML | BERAT | REGENERATION
    generator_version VARCHAR(30) NOT NULL,
    technical_rule_version VARCHAR(20),
    schema_version VARCHAR(20),
    schematron_version VARCHAR(20),
    -- "Bu XML hangi kayıtların hangi versiyonundan üretildi?" (spec §70)
    input_snapshot_json JSONB NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    created_by BIGINT
);
CREATE INDEX IF NOT EXISTS ix_edefter_gen_runs_period ON edefter_generation_runs (period_id, id);

-- ---------------------------------------------------------------------
-- edefter_artifacts (spec §22) - üretilen her dosya. is_immutable=TRUE olan
-- artifact ASLA overwrite edilmez; yeni sürüm YENİ generation_run + YENİ artifact.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_artifacts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),

    artifact_type VARCHAR(40) NOT NULL,     -- JOURNAL_XML | GENERAL_LEDGER_XML | JOURNAL_BERAT | GENERAL_LEDGER_BERAT | GIB_APPROVED_JOURNAL_BERAT | GIB_APPROVED_GENERAL_LEDGER_BERAT | SUBMISSION_RESPONSE | SIGNATURE_ENVELOPE
    book_type VARCHAR(20),                  -- JOURNAL | GENERAL_LEDGER
    part_number INT NOT NULL DEFAULT 1,     -- splitting (spec §37)

    file_name VARCHAR(255) NOT NULL,
    storage_key VARCHAR(500) NOT NULL,      -- mevcut yerel-disk deseni: uploads/edefter/{company}/{period}/...
    mime_type VARCHAR(100) NOT NULL DEFAULT 'application/xml',
    file_size BIGINT NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,

    technical_version VARCHAR(20),
    schema_version VARCHAR(20),
    schematron_version VARCHAR(20),
    generator_version VARCHAR(30),
    generation_run_id BIGINT REFERENCES edefter_generation_runs(id),

    is_immutable BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_edefter_artifacts_period ON edefter_artifacts (period_id, artifact_type, part_number);
CREATE INDEX IF NOT EXISTS ix_edefter_artifacts_hash ON edefter_artifacts (sha256_hash);

-- ---------------------------------------------------------------------
-- edefter_berats (spec §23) - berat yaşam döngüsü ayrıca izlenir.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_berats (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    book_type VARCHAR(20) NOT NULL,         -- JOURNAL | GENERAL_LEDGER
    part_number INT NOT NULL DEFAULT 1,
    artifact_id BIGINT REFERENCES edefter_artifacts(id),

    taxpayer_berat_hash VARCHAR(64),
    gib_approved_berat_hash VARCHAR(64),

    signature_metadata_json JSONB,

    gib_submission_id BIGINT,
    gib_response_id BIGINT,

    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',  -- EdefterBeratStatus
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    approved_at TIMESTAMP,

    CONSTRAINT uq_edefter_berats UNIQUE (company_id, period_id, book_type, part_number)
);
CREATE INDEX IF NOT EXISTS ix_edefter_berats_period ON edefter_berats (period_id);

-- ---------------------------------------------------------------------
-- edefter_signatures (spec §24) - HASH / SIGNATURE / CERTIFICATE / TIMESTAMP ayrı alanlar.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_signatures (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    artifact_id BIGINT NOT NULL REFERENCES edefter_artifacts(id),

    sha256_hash VARCHAR(64) NOT NULL,       -- imzalanan içeriğin hash'i (imza DEĞİL)

    signature_algorithm VARCHAR(60),
    signature_value TEXT,
    signature_format VARCHAR(30),           -- XAdES-BES | XAdES-T | CADES | PKCS7 | INTEGRATOR_OPAQUE ...

    certificate_serial VARCHAR(120),
    certificate_subject VARCHAR(500),
    certificate_valid_from TIMESTAMP,
    certificate_valid_to TIMESTAMP,

    signed_at TIMESTAMP,
    timestamp_token TEXT,
    timestamped_at TIMESTAMP,

    signer_provider VARCHAR(40) NOT NULL,   -- NOT_CONFIGURED | INTEGRATOR | LOCAL_MALI_MUHUR | CLOUD_HSM
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_edefter_signatures_artifact ON edefter_signatures (artifact_id);
