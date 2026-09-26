-- P3: ekran ziyareti (hangi ekranda ne kadar kalındı). Saklama süresi uygulama tarafında (varsayılan 365 gün) temizlenir.
CREATE TABLE IF NOT EXISTS screen_visits (
    id         BIGSERIAL PRIMARY KEY,
    company_id BIGINT       NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    user_id    BIGINT       NOT NULL,
    route      VARCHAR(120) NOT NULL,
    seconds    INT          NOT NULL,
    visited_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_screen_visits_company ON screen_visits (company_id, visited_at DESC);
