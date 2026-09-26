-- P5: platform duyuruları / bakım pencereleri ve şirket başına istek kotası.
CREATE TABLE IF NOT EXISTS platform_announcements (
    id           BIGSERIAL PRIMARY KEY,
    title        VARCHAR(150)  NOT NULL,
    body         VARCHAR(1000) NOT NULL,
    kind         VARCHAR(20)   NOT NULL DEFAULT 'INFO',   -- INFO, MAINTENANCE
    target_type  VARCHAR(10)   NOT NULL DEFAULT 'ALL',    -- ALL, COMPANY, SEGMENT
    target_value VARCHAR(60),
    starts_at    TIMESTAMP     NOT NULL,
    ends_at      TIMESTAMP     NOT NULL,
    created_by   BIGINT,
    created_at   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_platform_announcements_window ON platform_announcements (starts_at, ends_at);

-- Boş = sınırsız. Dakikada bu sayıdan fazla istek 429 (Retry-After) döner.
ALTER TABLE companies ADD COLUMN IF NOT EXISTS rate_limit_per_minute INT;
