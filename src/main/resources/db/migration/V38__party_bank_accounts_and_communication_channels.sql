-- bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 6/7 -
-- Müşteri/Tedarikçi Kaydet formundaki statik tekli "Banka IBAN Numarası" ve "E-Posta"/
-- "Telefon" alanları yerine dinamik, çoklu listeler (party_addresses/party_contacts, V22 ile
-- AYNI polimorfik desen: party_type + party_id).

-- =====================================================================
-- A. party_bank_accounts (bölüm 6) - "Banka Bilgileri" dinamik listesi.
-- =====================================================================
CREATE TABLE party_bank_accounts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    party_type VARCHAR(20) NOT NULL,
    party_id BIGINT NOT NULL,
    bank_name VARCHAR(150) NOT NULL,
    branch_code VARCHAR(20),
    iban VARCHAR(34) NOT NULL,
    account_holder_name VARCHAR(150),
    currency VARCHAR(3) NOT NULL DEFAULT 'TRY',
    swift_bic VARCHAR(11),
    is_default BOOLEAN NOT NULL DEFAULT false,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_party_bank_accounts_party ON party_bank_accounts(company_id, party_type, party_id) WHERE is_deleted = false;
-- bkz. party_contacts.ux_party_contacts_single_primary ile AYNI ilke - "Varsayılan Hesap"
-- tek bir satırla sınırlıdır.
CREATE UNIQUE INDEX ux_party_bank_accounts_single_default
    ON party_bank_accounts(company_id, party_type, party_id)
    WHERE is_default = true AND is_deleted = false;

-- =====================================================================
-- B. party_communication_channels (bölüm 7) - genel "İletişim" dinamik listesi. Kişi bazlı
-- "İletişim Kişileri" (party_contacts, full_name zorunlu) ile KARIŞTIRILMASIN - bu, departman/
-- amaç bazlı (Genel/Fatura/Muhasebe/Lojistik) iletişim KANALLARINI tutar.
-- =====================================================================
CREATE TABLE party_communication_channels (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    party_type VARCHAR(20) NOT NULL,
    party_id BIGINT NOT NULL,
    contact_type VARCHAR(20) NOT NULL DEFAULT 'GENEL', -- GENEL, FATURA, MUHASEBE, LOJISTIK
    email VARCHAR(150),
    phone VARCHAR(50),
    phone_extension VARCHAR(10),
    is_default BOOLEAN NOT NULL DEFAULT false,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_party_comm_channels_party ON party_communication_channels(company_id, party_type, party_id) WHERE is_deleted = false;
CREATE UNIQUE INDEX ux_party_comm_channels_single_default
    ON party_communication_channels(company_id, party_type, party_id)
    WHERE is_default = true AND is_deleted = false;

-- =====================================================================
-- C. Geriye Dönük Veri Taşıma - mevcut customers.iban/email/phone ve suppliers.iban/email/
-- phone dolu olan kayıtlar için, formun artık GERÇEKTEN göstereceği ilk (varsayılan) satırlar
-- otomatik üretilir (veri KAYBI yok - eski sütunlar da BİLİNÇLİ olarak DÜŞÜRÜLMEDİ, bkz.
-- CustomerController/SupplierController - GENEL+varsayılan kanalın senkron tutulması için hâlâ
-- kullanılıyor, bkz. PROGRESS.md madde 70).
INSERT INTO party_bank_accounts (company_id, party_type, party_id, bank_name, iban, is_default)
SELECT company_id, 'CUSTOMER', id, 'Banka', iban, true FROM customers WHERE iban IS NOT NULL AND TRIM(iban) <> '' AND is_deleted = false;
INSERT INTO party_bank_accounts (company_id, party_type, party_id, bank_name, iban, is_default)
SELECT company_id, 'SUPPLIER', id, 'Banka', iban, true FROM suppliers WHERE iban IS NOT NULL AND TRIM(iban) <> '' AND is_deleted = false;

INSERT INTO party_communication_channels (company_id, party_type, party_id, contact_type, email, phone, is_default)
SELECT company_id, 'CUSTOMER', id, 'GENEL', email, phone, true FROM customers
    WHERE is_deleted = false AND ((email IS NOT NULL AND TRIM(email) <> '') OR (phone IS NOT NULL AND TRIM(phone) <> ''));
INSERT INTO party_communication_channels (company_id, party_type, party_id, contact_type, email, phone, is_default)
SELECT company_id, 'SUPPLIER', id, 'GENEL', email, phone, true FROM suppliers
    WHERE is_deleted = false AND ((email IS NOT NULL AND TRIM(email) <> '') OR (phone IS NOT NULL AND TRIM(phone) <> ''));
