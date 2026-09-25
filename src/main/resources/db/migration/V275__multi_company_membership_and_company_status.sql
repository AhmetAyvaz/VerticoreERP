-- Çoklu şirket üyeliği: kimlik (users) ile şirket arasında çoktan çoğa üyelik. Mevcut users.company_id/role "ev üyeliği" olarak kalır.
CREATE TABLE IF NOT EXISTS user_company_memberships (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    company_id  BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    role        VARCHAR(50) NOT NULL,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    is_default  BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (user_id, company_id)
);
CREATE INDEX IF NOT EXISTS idx_ucm_company ON user_company_memberships (company_id);

INSERT INTO user_company_memberships (user_id, company_id, role, is_active, is_default)
SELECT u.id, u.company_id, u.role, COALESCE(u.is_active, TRUE), TRUE FROM users u
ON CONFLICT (user_id, company_id) DO NOTHING;

-- Şirket yaşam döngüsü ve paket alanları (mevcut şirketler ACTIVE, sınırsız).
ALTER TABLE companies ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE companies ADD COLUMN IF NOT EXISTS trial_ends_at DATE;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS plan_code VARCHAR(40);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS max_users INTEGER;
ALTER TABLE companies ADD COLUMN IF NOT EXISTS suspended_reason VARCHAR(255);

-- Paket: kapalı modüller (satır yoksa modül açık sayılır).
CREATE TABLE IF NOT EXISTS company_module_entitlements (
    company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
    module_key VARCHAR(40) NOT NULL,
    enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (company_id, module_key)
);

-- Oturum hangi şirkete ait + kullanıcının en son gerçek etkileşimi (aktif/pasif ayrımı için).
ALTER TABLE user_sessions ADD COLUMN IF NOT EXISTS company_id BIGINT;
ALTER TABLE user_sessions ADD COLUMN IF NOT EXISTS last_activity_at TIMESTAMP;
