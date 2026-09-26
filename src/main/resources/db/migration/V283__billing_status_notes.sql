-- P4: abonelik/tahsilat durumu (ödeme gecikmesi → ek süre → askı → iptal), müşteri segmenti ve destek notları.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS billing_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE companies ADD COLUMN IF NOT EXISTS billing_status_at TIMESTAMP;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS grace_ends_at DATE;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS segment VARCHAR(30);

CREATE TABLE IF NOT EXISTS company_notes (
    id         BIGSERIAL PRIMARY KEY,
    company_id BIGINT       NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    note       VARCHAR(1000) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_company_notes_company ON company_notes (company_id, created_at DESC);
