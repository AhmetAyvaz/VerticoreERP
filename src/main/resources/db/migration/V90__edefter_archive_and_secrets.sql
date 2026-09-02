-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - Arşiv kayıtları (birincil + ikincil kopya, bütünlük)
-- ve şifreli kimlik bilgisi deposu.
-- =====================================================================

-- ---------------------------------------------------------------------
-- edefter_archive_records (spec §41-44) - Immutable, tamper-evident, auditable.
-- copy_type: PRIMARY (birincil muhafaza) | SECONDARY (ikincil kopya - birincil
-- sorumluluğu ORTADAN KALDIRMAZ, spec §43).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_archive_records (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    artifact_id BIGINT NOT NULL REFERENCES edefter_artifacts(id),

    copy_type VARCHAR(20) NOT NULL DEFAULT 'PRIMARY',  -- PRIMARY | SECONDARY
    storage_key VARCHAR(500) NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,       -- arşivlendiği andaki hash (nightly scan bununla kıyaslar)

    -- Nightly Archive Integrity Job (spec §44): stored hash VS calculated hash.
    last_verified_at TIMESTAMP,
    last_verify_result VARCHAR(20),         -- OK | MISMATCH | MISSING | UNREADABLE

    retention_policy VARCHAR(40),           -- örn. "STATUTORY_10Y"
    retention_rule_version VARCHAR(20),
    retain_until DATE,

    created_at TIMESTAMP NOT NULL DEFAULT now(),

    CONSTRAINT uq_edefter_archive UNIQUE (artifact_id, copy_type)
);
CREATE INDEX IF NOT EXISTS ix_edefter_archive_period ON edefter_archive_records (period_id);
CREATE INDEX IF NOT EXISTS ix_edefter_archive_verify ON edefter_archive_records (last_verify_result);

-- ---------------------------------------------------------------------
-- edefter_secrets (spec §26) - sertifika PIN / HSM password / API secret /
-- integration credential PLAINTEXT SAKLANMAZ. Uygulama katmanında AES-256-GCM
-- ile şifrelenir; master anahtar SERP_SECRET_KEY ortam değişkeninden gelir
-- (koda gömülmez, loglanmaz). Üretimde bu tablonun önüne OS/bulut secret
-- store konması ÖNERİLİR - EdefterSecretService arayüzü değişmeden geçilir.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_secrets (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    secret_key VARCHAR(80) NOT NULL,        -- örn. INTEGRATOR_API_KEY, SIGNING_CERT_PIN, HSM_PASSWORD
    ciphertext TEXT NOT NULL,               -- Base64(AES-GCM ciphertext + tag)
    iv VARCHAR(48) NOT NULL,                -- Base64(12-byte GCM nonce)
    algorithm VARCHAR(30) NOT NULL DEFAULT 'AES-256-GCM',
    key_version INT NOT NULL DEFAULT 1,     -- master anahtar rotasyonu için
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    rotated_at TIMESTAMP,
    CONSTRAINT uq_edefter_secrets UNIQUE (company_id, secret_key)
);
CREATE INDEX IF NOT EXISTS ix_edefter_secrets_company ON edefter_secrets (company_id);
