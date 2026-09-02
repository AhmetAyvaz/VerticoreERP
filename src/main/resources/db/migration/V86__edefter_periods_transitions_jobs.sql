-- =====================================================================
-- PROGRESS madde 127 FAZ 1 - e-Defter dönem modeli, state machine izi, async job kaydı.
-- =====================================================================

-- ---------------------------------------------------------------------
-- edefter_periods (spec §5) - mali yıl başına 12 AYLIK dönem. QUARTERLY YOKTUR.
-- accounting_period_status (muhasebe kapanışı) ile edefter_lock_status (e-Defter
-- değişmezliği) BİLİNÇLİ olarak AYRI kolonlardır (spec §6).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_periods (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    fiscal_year_id BIGINT NOT NULL REFERENCES fiscal_years(id),

    period_year INT NOT NULL,
    period_month INT NOT NULL CHECK (period_month BETWEEN 1 AND 12),

    start_date DATE NOT NULL,
    end_date DATE NOT NULL,

    -- Merkezi state machine (spec §7). EdefterState enum ile birebir.
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',

    -- Muhasebe döneminin normal işlemlere kapanması (FiscalYear/ACCT_LOCK_DATE'den türetilir).
    accounting_period_status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    -- e-Defter kapsamındaki kayıtların dokunulamaz hale gelmesi.
    edefter_lock_status VARCHAR(20) NOT NULL DEFAULT 'UNLOCKED',

    start_journal_number BIGINT,
    end_journal_number BIGINT,

    journal_entry_count INT NOT NULL DEFAULT 0,
    total_debit NUMERIC(20,2) NOT NULL DEFAULT 0,
    total_credit NUMERIC(20,2) NOT NULL DEFAULT 0,

    precheck_run_id BIGINT,
    numbering_run_id BIGINT,
    generation_run_id BIGINT,
    signing_run_id BIGINT,
    submission_id BIGINT,

    deadline_rule_version VARCHAR(20),
    technical_rule_version VARCHAR(20),
    submission_deadline DATE,

    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    locked_at TIMESTAMP,

    CONSTRAINT uq_edefter_periods UNIQUE (company_id, fiscal_year_id, period_year, period_month)
);
CREATE INDEX IF NOT EXISTS ix_edefter_periods_company ON edefter_periods (company_id);
CREATE INDEX IF NOT EXISTS ix_edefter_periods_fy ON edefter_periods (fiscal_year_id);
CREATE INDEX IF NOT EXISTS ix_edefter_periods_ym ON edefter_periods (company_id, period_year, period_month);
CREATE INDEX IF NOT EXISTS ix_edefter_periods_status ON edefter_periods (status);

-- ---------------------------------------------------------------------
-- edefter_state_transitions (spec §7.2) - HER state geçişi buraya yazılır.
-- Append-only (uygulama katmanında; DELETE/UPDATE yapılmaz).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_state_transitions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    period_id BIGINT NOT NULL REFERENCES edefter_periods(id),
    from_state VARCHAR(30),
    to_state VARCHAR(30) NOT NULL,
    user_id BIGINT,
    reason VARCHAR(1000),
    job_id VARCHAR(64),
    correlation_id VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_edefter_transitions_period ON edefter_state_transitions (period_id, id);

-- ---------------------------------------------------------------------
-- edefter_jobs (spec §47-49, §72) - ağır işlemler HTTP isteği içinde çalışmaz;
-- 202 Accepted + job_id döner, kullanıcı status'u poll eder. idempotency_key ile
-- aynı (period, operation) için paralel/çift çalıştırma engellenir (§49).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS edefter_jobs (
    id BIGSERIAL PRIMARY KEY,
    job_id VARCHAR(64) NOT NULL UNIQUE,
    company_id BIGINT NOT NULL,
    period_id BIGINT REFERENCES edefter_periods(id),
    operation VARCHAR(40) NOT NULL,          -- EdefterJobOperation enum
    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED',  -- QUEUED | RUNNING | SUCCEEDED | FAILED | CANCELLED
    idempotency_key VARCHAR(120) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    started_at TIMESTAMP,
    finished_at TIMESTAMP,
    duration_ms BIGINT,
    error_code VARCHAR(60),
    error_message TEXT,
    progress_json JSONB,
    -- Aynı period+operation için AYNI ANDA yalnızca bir aktif job (QUEUED/RUNNING) olabilir;
    -- bunu servis katmanı (findActiveByPeriodAndOperation) + bu unique idempotency anahtarı
    -- birlikte garanti eder.
    CONSTRAINT uq_edefter_jobs_idem UNIQUE (idempotency_key)
);
CREATE INDEX IF NOT EXISTS ix_edefter_jobs_company ON edefter_jobs (company_id);
CREATE INDEX IF NOT EXISTS ix_edefter_jobs_period_op ON edefter_jobs (period_id, operation, status);
CREATE INDEX IF NOT EXISTS ix_edefter_jobs_status ON edefter_jobs (status);
