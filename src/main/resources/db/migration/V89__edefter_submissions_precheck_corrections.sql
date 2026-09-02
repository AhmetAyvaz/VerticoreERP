-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - GİB gönderim, ön-kontrol bulguları, düzeltme vakaları.
-- =====================================================================

-- ---------------------------------------------------------------------
-- edefter_submissions (spec §30-33) - GİB / özel entegratör gönderimi.
-- idempotency_key (§31): (company, period, artifact_hash, submission_type)'tan
-- deterministik üretilir - retry AYNI submission'ı bulur, YENİSİNİ yaratmaz.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_submissions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),

    provider VARCHAR(40) NOT NULL,          -- GIB_DIRECT | PRIVATE_INTEGRATOR | MOCK | SANDBOX | NOT_CONFIGURED
    environment VARCHAR(20) NOT NULL,       -- TEST | PRODUCTION | SANDBOX

    idempotency_key VARCHAR(160) NOT NULL,
    request_id VARCHAR(64),
    correlation_id VARCHAR(64) NOT NULL,

    submitted_at TIMESTAMP,

    status VARCHAR(30) NOT NULL DEFAULT 'CREATED',  -- CREATED | SUBMITTING | SUBMITTED | GIB_PROCESSING | GIB_APPROVED | GIB_REJECTED | FAILED | TIMEOUT

    response_code VARCHAR(60),
    response_message TEXT,

    gib_reference VARCHAR(120),
    gib_submission_id VARCHAR(120),

    retry_count INT NOT NULL DEFAULT 0,
    last_error_code VARCHAR(60),
    last_error_message TEXT,
    -- transient (retry edilebilir) vs permanent (retry EDİLMEZ) sınıflandırması (spec §32)
    last_error_class VARCHAR(20),           -- TRANSIENT | PERMANENT | UNKNOWN

    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),

    CONSTRAINT uq_edefter_submissions_idem UNIQUE (idempotency_key)
);
CREATE INDEX IF NOT EXISTS ix_edefter_submissions_period ON edefter_submissions (period_id);
CREATE INDEX IF NOT EXISTS ix_edefter_submissions_status ON edefter_submissions (status);

-- ---------------------------------------------------------------------
-- edefter_precheck_results (spec §10-12) - ön-uçuş denetim bulguları.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_precheck_results (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    run_id BIGINT NOT NULL,                 -- aynı precheck çalıştırmasının tüm satırları

    check_group VARCHAR(20) NOT NULL,       -- ACCOUNTING | DOCUMENT | TECHNICAL
    code VARCHAR(30) NOT NULL,              -- AUD-001 .. AUD-010, DOC-xxx, TEC-xxx
    severity VARCHAR(20) NOT NULL,          -- ERROR | WARNING | INFO
    entity_type VARCHAR(40),
    entity_id BIGINT,
    message TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_edefter_precheck_run ON edefter_precheck_results (run_id);
CREATE INDEX IF NOT EXISTS ix_edefter_precheck_period ON edefter_precheck_results (period_id, run_id);

-- ---------------------------------------------------------------------
-- edefter_correction_cases (spec §39-40) - kilitli dönemdeki hatalar için
-- YAPILANDIRILMIŞ düzeltme vakası. Düzeltme yöntemi TEK bir "sonraki aya ters
-- kayıt" kuralına HARD-CODE EDİLMEZ - correction_type + dönem/submission
-- durumuna göre strateji seçilir.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_correction_cases (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    original_period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    original_journal_entry_id BIGINT,

    correction_type VARCHAR(40) NOT NULL,   -- REVERSAL | ADJUSTMENT | OMITTED_ENTRY | WRONG_ACCOUNT | WRONG_AMOUNT | WRONG_DOCUMENT_REFERENCE | TECHNICAL_REGENERATION | OTHER
    reason TEXT NOT NULL,

    corrective_period_id BIGINT REFERENCES edefter_periods(id),
    corrective_journal_entry_id BIGINT,

    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',  -- DRAFT | PENDING_APPROVAL | APPROVED | APPLIED | REJECTED | CANCELLED

    approved_by BIGINT,
    approved_at TIMESTAMP,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_edefter_corrections_original ON edefter_correction_cases (original_period_id);
CREATE INDEX IF NOT EXISTS ix_edefter_corrections_status ON edefter_correction_cases (status);
