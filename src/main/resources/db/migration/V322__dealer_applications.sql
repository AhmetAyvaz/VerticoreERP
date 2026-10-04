-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S3b. B2B bayi başvurusu: bayi kendi doldurur, kurum onaylar, onayda ERP'de cari açılır/bağlanır.
CREATE TABLE dealer_applications (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    status VARCHAR(10) NOT NULL DEFAULT 'SUBMITTED',
    company_name VARCHAR(200) NOT NULL,
    tax_number VARCHAR(11) NOT NULL,
    tax_office VARCHAR(100),
    address VARCHAR(500),
    city VARCHAR(100),
    district VARCHAR(100),
    phone VARCHAR(30),
    contact_name VARCHAR(150) NOT NULL,
    contact_email VARCHAR(254) NOT NULL,
    contact_phone VARCHAR(30),
    bank_reference VARCHAR(1000),
    trade_reference VARCHAR(1000),
    reject_reason VARCHAR(500),
    customer_id BIGINT,
    linked_existing_customer BOOLEAN NOT NULL DEFAULT FALSE,
    decided_by BIGINT,
    decided_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_dealer_applications_status CHECK (status IN ('SUBMITTED', 'APPROVED', 'REJECTED'))
);
-- aynı vitrinde aynı VKN için tek bekleyen başvuru
CREATE UNIQUE INDEX ux_dealer_applications_pending ON dealer_applications (storefront_id, tax_number) WHERE status = 'SUBMITTED';
CREATE INDEX ix_dealer_applications_company ON dealer_applications (company_id, storefront_id, status);

CREATE TABLE dealer_application_documents (
    id BIGSERIAL PRIMARY KEY,
    application_id BIGINT NOT NULL REFERENCES dealer_applications(id) ON DELETE CASCADE,
    file_name VARCHAR(200) NOT NULL,
    content_type VARCHAR(50) NOT NULL,
    size_bytes INTEGER NOT NULL,
    data BYTEA NOT NULL
);
CREATE INDEX ix_dealer_application_documents_app ON dealer_application_documents (application_id);

-- Davet jetonu (bayi yöneticisi şifresini ilk kez belirler) ve devre dışı hesap durumu
ALTER TABLE storefront_account_tokens DROP CONSTRAINT ck_storefront_account_tokens_purpose;
ALTER TABLE storefront_account_tokens ADD CONSTRAINT ck_storefront_account_tokens_purpose
    CHECK (purpose IN ('EMAIL_VERIFY', 'PASSWORD_RESET', 'INVITE'));
ALTER TABLE storefront_accounts DROP CONSTRAINT ck_storefront_accounts_status;
ALTER TABLE storefront_accounts ADD CONSTRAINT ck_storefront_accounts_status
    CHECK (status IN ('PENDING', 'ACTIVE', 'DISABLED', 'DELETED'));
