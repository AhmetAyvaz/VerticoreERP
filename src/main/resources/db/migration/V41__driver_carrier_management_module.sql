-- bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
-- Architecture" master prompt bölüm 6 - Şoför Kartı Yönetimi ve e-İrsaliye Oto-Doldurma
-- Modülü. Tablo adı GÖREV metninde "drivers / soforler" olarak birlikte anıldı - İngilizce
-- tablo adı kodun geri kalanının (customers/suppliers/warehouses vb.) konvansiyonuyla
-- tutarlı olması için `drivers` seçildi.
CREATE TABLE drivers (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    driver_full_name VARCHAR(100) NOT NULL,
    -- TC vatandaşı için 11 haneli TCKN (MOD11 doğrulaması uygulama katmanında), yabancı için
    -- alfanümerik pasaport no - bu yüzden serbest VARCHAR, sabit CHECK kısıtı YOK.
    driver_national_id VARCHAR(20) NOT NULL,
    -- Boşluksuz, büyük harf formatlanmış (bkz. DriverService) saklanır.
    default_plate VARCHAR(15) NOT NULL,
    carrier_type VARCHAR(10) NOT NULL, -- SIRKET, SAHIS
    carrier_title VARCHAR(150) NOT NULL,
    carrier_tax_or_national_id VARCHAR(11) NOT NULL, -- SIRKET->10 haneli VKN, SAHIS->11 haneli TCKN
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_by BIGINT,
    created_at TIMESTAMP DEFAULT now(),
    is_deleted BOOLEAN NOT NULL DEFAULT false
);
CREATE INDEX idx_drivers_company ON drivers (company_id) WHERE is_deleted = false;

-- bkz. GÖREV bölüm 6.C - İrsaliye formundaki "Şoför Seç" akışının oto-doldurduğu, DeliveryNote
-- üzerinde henüz karşılığı olmayan tek yeni alan ("Taşıyıcı Firma İsmi" - vehicle_plate/
-- carrier_tax_number/driver_name zaten V18/madde48'den beri VARDI). `driver_id` yalnızca HANGİ
-- şoförün seçildiğini hatırlamak içindir (gelecekte raporlama) - asıl yasal/e-İrsaliye kaydı
-- HER ZAMAN aşağıdaki snapshot alanlarındandır (şoför kartı sonradan değişse bu irsaliye
-- ETKİLENMEZ - unitMultiplier/unitPrice satır-snapshot ilkesiyle AYNI).
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS carrier_title VARCHAR(150);
ALTER TABLE delivery_notes ADD COLUMN IF NOT EXISTS driver_id BIGINT REFERENCES drivers(id);
