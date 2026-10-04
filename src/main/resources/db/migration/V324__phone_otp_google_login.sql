-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S3d. Telefon doğrulama (SMS OTP) ve Google ile giriş.
ALTER TABLE storefront_accounts ADD COLUMN phone_verified_at TIMESTAMP;
-- Google OAuth istemci kimliği genel (sır olmayan) bir değerdir; kurum kendi Google Cloud projesinden alır. Boş = Google ile giriş kapalı.
ALTER TABLE storefronts ADD COLUMN google_client_id VARCHAR(150);

CREATE TABLE storefront_phone_otps (
    id BIGSERIAL PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id) ON DELETE CASCADE,
    phone VARCHAR(15) NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    salt VARCHAR(32) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_storefront_phone_otps_account ON storefront_phone_otps (account_id, id DESC);
CREATE INDEX ix_storefront_phone_otps_phone ON storefront_phone_otps (phone, created_at);
