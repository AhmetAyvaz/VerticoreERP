-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5 - Faz S / S3a. Vitrin hesapları (B2C üye / B2B bayi kullanıcısı), tek kullanımlık jetonlar ve oturumlar.
-- ERP kullanıcılarından (users) AYRIDIR: vitrin hesabı ERP'ye hiçbir yetkiyle girmez. Jeton ve oturum anahtarları yalnız SHA-256 özeti olarak saklanır.
CREATE TABLE storefront_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    account_type VARCHAR(10) NOT NULL,
    email VARCHAR(254) NOT NULL,
    phone VARCHAR(30),
    full_name VARCHAR(150),
    password_hash VARCHAR(100),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    email_verified_at TIMESTAMP,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMP,
    last_login_at TIMESTAMP,
    customer_id BIGINT,
    dealer_role VARCHAR(10),
    totp_secret VARCHAR(200),
    totp_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_storefront_accounts_type CHECK (account_type IN ('B2C_MEMBER', 'B2B_USER')),
    CONSTRAINT ck_storefront_accounts_status CHECK (status IN ('PENDING', 'ACTIVE', 'DELETED')),
    CONSTRAINT ck_storefront_accounts_role CHECK (dealer_role IS NULL OR dealer_role IN ('ADMIN', 'ORDERER', 'VIEWER'))
);
CREATE UNIQUE INDEX ux_storefront_accounts_email ON storefront_accounts (storefront_id, lower(email)) WHERE status <> 'DELETED';
CREATE INDEX ix_storefront_accounts_company ON storefront_accounts (company_id, storefront_id);

CREATE TABLE storefront_account_tokens (
    id BIGSERIAL PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    purpose VARCHAR(20) NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_storefront_account_tokens_purpose CHECK (purpose IN ('EMAIL_VERIFY', 'PASSWORD_RESET'))
);
CREATE INDEX ix_storefront_account_tokens_account ON storefront_account_tokens (account_id, purpose);

CREATE TABLE storefront_sessions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    last_seen_at TIMESTAMP NOT NULL DEFAULT now(),
    expires_at TIMESTAMP NOT NULL,
    impersonated_by BIGINT
);
CREATE INDEX ix_storefront_sessions_account ON storefront_sessions (account_id);
