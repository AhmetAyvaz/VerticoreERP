-- P6: ayrılan müşteri için dışa aktarma → bekleme süresi → kalıcı silme ve silme sertifikası.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS offboarding_started_at TIMESTAMP;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS delete_after DATE;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS export_done_at TIMESTAMP;

-- Şirket silinince kalır: FK yok (şirket satırı artık yok). İçerik yalnızca özet ve sayımdır, kişisel veri taşımaz.
CREATE TABLE IF NOT EXISTS company_deletion_certificates (
    id            BIGSERIAL PRIMARY KEY,
    company_id    BIGINT       NOT NULL,
    company_name  VARCHAR(255) NOT NULL,
    tax_number    VARCHAR(20),
    reason        VARCHAR(500) NOT NULL,
    deleted_by    BIGINT,
    deleted_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    total_rows    BIGINT       NOT NULL,
    table_counts  TEXT         NOT NULL,   -- {"tablo": satır,...}
    sha256        VARCHAR(64)  NOT NULL
);
