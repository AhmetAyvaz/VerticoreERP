-- =====================================================================
-- ILETISIM KISILERI (party_contacts) VE CIFT VARSAYILAN ADRES (bkz. GÖREV
-- bölüm 4, madde 44 - Tam Sayfa Form Donusumu, Coklu Adres ve Iletisim
-- Mimarisi Refactoring).
-- =====================================================================

-- =====================================================================
-- A. party_contacts - Musteri/Tedarikci Tanimlama'nin yeni "Iletisim
-- Kisileri" bolumu (bkz. GÖREV bölüm 4.A). party_addresses ile AYNI
-- polimorfik desen (party_type ile Musteri/Tedarikci'ye baglanir).
-- =====================================================================
CREATE TABLE party_contacts (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    party_type VARCHAR(20) NOT NULL,
    party_id BIGINT NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    job_title VARCHAR(100),
    email VARCHAR(150),
    phone VARCHAR(50),
    phone_extension VARCHAR(10),
    is_primary BOOLEAN NOT NULL DEFAULT false,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX ix_party_contacts_party ON party_contacts(company_id, party_type, party_id) WHERE is_deleted = false;

-- bkz. GÖREV bölüm 4.A - "Sadece bir kişi varsayılan temsilci olarak seçilebilir" - DB
-- seviyesinde de zorunlu kilinir (PartyContactUpsertService/PartyContactController
-- zaten "once digerlerini temizle, sonra true'ya cek" sirasiyla bunu ihlal etmez).
CREATE UNIQUE INDEX ux_party_contacts_single_primary
    ON party_contacts(company_id, party_type, party_id)
    WHERE is_primary = true AND is_deleted = false;

-- =====================================================================
-- B. party_addresses - eski tekil is_default yerine BAGIMSIZ iki switch
-- (bkz. GÖREV bölüm 4.B). Mevcut veri: is_default=true VE address_type
-- BILLING/BOTH ise is_default_billing=true; SHIPPING/BOTH ise
-- is_default_shipping=true (BOTH -> her ikisi de true, eski "tek varsayilan
-- hem fatura hem sevkiyat" semantigiyle birebir tutarli).
-- =====================================================================
ALTER TABLE party_addresses ADD COLUMN is_default_billing BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE party_addresses ADD COLUMN is_default_shipping BOOLEAN NOT NULL DEFAULT false;

UPDATE party_addresses SET is_default_billing = true WHERE is_default = true AND address_type IN ('BILLING', 'BOTH');
UPDATE party_addresses SET is_default_shipping = true WHERE is_default = true AND address_type IN ('SHIPPING', 'BOTH');

ALTER TABLE party_addresses DROP COLUMN is_default;

-- bkz. GÖREV bölüm 4.B - "Aynı anda yalnızca tek bir adres varsayılan Fatura Adresi,
-- tek bir adres varsayılan Sevkiyat Adresi olabilir" - DB seviyesinde de zorunlu kilinir.
CREATE UNIQUE INDEX ux_party_addresses_single_default_billing
    ON party_addresses(company_id, party_type, party_id)
    WHERE is_default_billing = true AND is_deleted = false;
CREATE UNIQUE INDEX ux_party_addresses_single_default_shipping
    ON party_addresses(company_id, party_type, party_id)
    WHERE is_default_shipping = true AND is_deleted = false;
