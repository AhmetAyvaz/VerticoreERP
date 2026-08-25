-- bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
-- bölüm 2 (Dinamik Çoklu Adres ve İletişim Bilgileri). `party_addresses` (V15, PartyType
-- CUSTOMER/SUPPLIER'a özgü Fatura/Sevkiyat varsayılan ikilisi ve telefon kolonu olmayan bir
-- şema) BİLİNÇLİ olarak yeniden kullanılmadı - Personel adresleri (Ev/İş/Acil Durum + tek bir
-- Telefon alanı + tek bir Varsayılan switch'i) kavramsal olarak farklı olduğundan kendi
-- (küçük, HR'a özgü) tablosunu alır.
CREATE TABLE employee_addresses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    address_type VARCHAR(20) NOT NULL DEFAULT 'EV',
    city VARCHAR(100),
    district VARCHAR(100),
    full_address TEXT,
    phone VARCHAR(30),
    is_default BOOLEAN NOT NULL DEFAULT false,
    is_deleted BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_employee_addresses_employee ON employee_addresses (company_id, employee_id, is_deleted);

-- bkz. GÖREV bölüm 4 - "İşten Çıkar" onay popup'ı artık tarih İLE BİRLİKTE bir neden de alır
-- (eskiden yalnızca terminationDate vardı, bkz. EmployeeService#terminate).
ALTER TABLE employees ADD COLUMN termination_reason TEXT;
