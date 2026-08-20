-- =====================================================================
-- UI FORM STANDARDIZASYONU, COKLU ADRES ALTYAPISI, SEKMELI TASARIM VE
-- STANDART DROPDOWN VERI ENTEGRASYONU
-- bkz. PROGRESS.md madde 34.
--
-- KAPSAM KARARLARI (kullaniciyla teyit edildi):
--   1. Il (81) + Ilce (~973) gercek veriyle seed edildi (V14); Mahalle
--      icin guvenilir eksiksiz kaynak olmadigindan Faz 2'ye birakildi -
--      party_addresses.neighborhood su an serbest metin (TEXT).
--   2. Eski customers/suppliers.country/city/district/full_address/
--      postal_code kolonlari, gorevde ISTENDIGI GIBI, veri once
--      party_addresses'e TASINDIKTAN SONRA DROP edilir (geri donusu
--      olmayan bir degisiklik - CustomerController/SupplierController/
--      CustomerForm.tsx/SupplierForm.tsx bu migration'la ES ZAMANLI
--      olarak party_addresses kullanacak sekilde guncellendi).
-- =====================================================================

-- =====================================================================
-- A. field_definitions.group_key - Kurulum "Alan Ayarlari" + yeni Sekmeli
-- UI'nin ayni kaynaktan (field_definitions) beslenmesi icin. useFieldDefinitions
-- hook'u alanlari bu deger bazinda gruplayip ilgili sekmenin altina render eder.
-- =====================================================================
ALTER TABLE field_definitions ADD COLUMN group_key VARCHAR(30);

-- sales.customers.form / purchases.suppliers.form: GENERAL/CONTACT/FINANCE
-- (ADDRESS grubu YOK artik - adres artik field_definitions'ta tekil bir alan
-- degil, ayri "Adresler" sekmesindeki dinamik party_addresses listesi).
UPDATE field_definitions SET group_key = 'GENERAL'
WHERE company_id = 1 AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form')
  AND field_key IN ('company_name', 'tax_number', 'tax_office', 'customer_code', 'supplier_code', 'plasiyer_kodu', 'is_efaktura_user');

UPDATE field_definitions SET group_key = 'CONTACT'
WHERE company_id = 1 AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form')
  AND field_key IN ('email', 'phone');

UPDATE field_definitions SET group_key = 'FINANCE'
WHERE company_id = 1 AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form')
  AND field_key IN ('iban', 'risk_limiti');

-- inventory.products.form: Genel / Stok / Fiyatlandirma / Birimler (urune ozel
-- sekme adlari - group_key jenerik bir mekanizma, degerleri ekrana ozel olabilir).
UPDATE field_definitions SET group_key = 'GENERAL'
WHERE company_id = 1 AND screen_key = 'inventory.products.form' AND field_key IN ('product_name', 'product_type');
UPDATE field_definitions SET group_key = 'STOCK'
WHERE company_id = 1 AND screen_key = 'inventory.products.form' AND field_key IN ('critical_stock_level', 'raf_lokasyon_kodu');
UPDATE field_definitions SET group_key = 'PRICING'
WHERE company_id = 1 AND screen_key = 'inventory.products.form' AND field_key IN ('purchase_price', 'sales_price', 'purchase_vat_rate', 'sales_vat_rate');
UPDATE field_definitions SET group_key = 'UNIT'
WHERE company_id = 1 AND screen_key = 'inventory.products.form' AND field_key = 'unit';

-- finance.accounts.form: Genel Bilgiler / Banka Bilgileri.
UPDATE field_definitions SET group_key = 'GENERAL'
WHERE company_id = 1 AND screen_key = 'finance.accounts.form' AND field_key IN ('account_code', 'account_name', 'account_type');
UPDATE field_definitions SET group_key = 'FINANCE'
WHERE company_id = 1 AND screen_key = 'finance.accounts.form' AND field_key IN ('bank_name', 'iban');

-- =====================================================================
-- B. party_addresses - Coklu adres altyapisi (1:N). Tekil cari adres
-- kolonlarinin yerini alir. company_id ile scoped, party_type (CUSTOMER/
-- SUPPLIER, bkz. com.serp.domain.common.PartyType) + party_id ile
-- musteri/tedarikciye baglanir (polimorfik iliski - ayrı customer_addresses/
-- supplier_addresses tablosu yerine tek tablo, cunku Fatura/Irsaliye
-- tuketim noktasi her iki party tipini de ayni sekilde sorgulayacak).
-- =====================================================================
CREATE TABLE party_addresses (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    party_type VARCHAR(20) NOT NULL,
    party_id BIGINT NOT NULL,
    title VARCHAR(100),
    address_type VARCHAR(20) NOT NULL DEFAULT 'BOTH',
    country VARCHAR(100),
    city VARCHAR(100),
    district VARCHAR(100),
    neighborhood VARCHAR(150),
    full_address TEXT,
    postal_code VARCHAR(10),
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_party_addresses_lookup ON party_addresses (company_id, party_type, party_id) WHERE is_deleted = FALSE;

-- --- VERI TASIMA (veri kaybi engeli): yalnizca GERCEKTEN adres verisi olan
-- musteri/tedarikci kayitlari tasinir (bos junk satir uretilmez). Tasinan
-- her kayit address_type='BOTH' + is_default=true olarak isaretlenir -
-- eski sistemde tek bir adres hem fatura hem sevkiyat icin kullaniliyordu.
INSERT INTO party_addresses (company_id, party_type, party_id, title, address_type, country, city, district, full_address, postal_code, is_default, created_at, updated_at)
SELECT company_id, 'CUSTOMER', id, 'Varsayilan Adres', 'BOTH', country, city, district, full_address, postal_code, true, now(), now()
FROM customers
WHERE coalesce(btrim(country), '') <> '' OR coalesce(btrim(city), '') <> '' OR coalesce(btrim(district), '') <> ''
   OR coalesce(btrim(full_address), '') <> '' OR coalesce(btrim(postal_code), '') <> '';

INSERT INTO party_addresses (company_id, party_type, party_id, title, address_type, country, city, district, full_address, postal_code, is_default, created_at, updated_at)
SELECT company_id, 'SUPPLIER', id, 'Varsayilan Adres', 'BOTH', country, city, district, full_address, postal_code, true, now(), now()
FROM suppliers
WHERE coalesce(btrim(country), '') <> '' OR coalesce(btrim(city), '') <> '' OR coalesce(btrim(district), '') <> ''
   OR coalesce(btrim(full_address), '') <> '' OR coalesce(btrim(postal_code), '') <> '';

-- --- Eski tekil adres kolonlarini DROP et (veri tasindiktan SONRA).
ALTER TABLE customers DROP COLUMN country, DROP COLUMN city, DROP COLUMN district, DROP COLUMN full_address, DROP COLUMN postal_code;
ALTER TABLE suppliers DROP COLUMN country, DROP COLUMN city, DROP COLUMN district, DROP COLUMN full_address, DROP COLUMN postal_code;

-- --- Bu 5 fiziksel alan artik customers/suppliers'ta tekil kolon olarak yok -
-- field_definitions'taki eski satirlari yumusak-sil (is_deleted=true). Yeni
-- "Adresler" sekmesi bunlarin yerine field_definitions'tan BAGIMSIZ, ozel bir
-- dinamik liste bileseni (bkz. CustomerForm.tsx AddressManager) ile calisir.
UPDATE field_definitions SET is_deleted = true, updated_at = now()
WHERE company_id = 1 AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form')
  AND field_key IN ('country', 'city', 'district', 'full_address', 'postal_code');

-- =====================================================================
-- C. Fatura/Irsaliye adres tuketimi: cari secildiginde serbest metin
-- DEGIL, o carinin party_addresses'teki tanimli adreslerinden biri
-- secilir (Fatura icin BILLING/BOTH, Irsaliye icin SHIPPING/BOTH filtreli).
-- =====================================================================
ALTER TABLE invoices ADD COLUMN billing_address_id BIGINT REFERENCES party_addresses(id);
ALTER TABLE delivery_notes ADD COLUMN shipping_address_id BIGINT REFERENCES party_addresses(id);

-- =====================================================================
-- D. Standart Master Veri / Dropdown Donusumleri (ADIM 1)
-- =====================================================================
-- KDV Orani: NUMBER -> DROPDOWN (%0/%1/%10/%20 standart oranlar).
UPDATE field_definitions SET field_type = 'DROPDOWN', dropdown_options = '0,1,10,20'
WHERE company_id = 1 AND is_deleted = false
  AND ((screen_key IN ('sales.invoices.form', 'purchases.invoices.form', 'sales.van_sales.form') AND field_key = 'vat_rate')
    OR (screen_key = 'inventory.products.form' AND field_key IN ('purchase_vat_rate', 'sales_vat_rate')));

-- Birim: TEXT -> DROPDOWN standart birim listesi.
UPDATE field_definitions SET field_type = 'DROPDOWN', dropdown_options = 'ADET,KG,METRE,KOLI,LITRE'
WHERE company_id = 1 AND screen_key = 'inventory.products.form' AND field_key = 'unit' AND is_deleted = false;

-- Para Birimi: cash_bank_accounts.currency kolonu V1'den beri VAR ama hicbir
-- controller/formda kullanilmiyordu (denetimde bulundu) - field_definitions'a
-- eklenip CashBankAccountController/CashBankAccountFormPage.tsx'e kablolandi.
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type, dropdown_options, is_active, is_required, group_key)
VALUES (1, 'finance.accounts.form', 'Kasa/Banka Hesabi Tanimlama', 'currency', 'Para Birimi',
        'Hesabin tutuldugu para birimi (ISO 4217 kodu).', 'HEADER', 'DROPDOWN', 'TRY,USD,EUR,GBP', true, true, 'FINANCE')
ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;

-- Odeme Yontemi: yeni alan, finance.transactions.form (Tahsilat/Odeme aracı -
-- mevcut payment_type TAHSILAT/ODEME YONUNU, bu YENI alan ise Nakit/Kredi
-- Karti/Havale-EFT/Cek-Senet ARACINI belirtir, ikisi farkli kavramlar).
ALTER TABLE payments ADD COLUMN payment_method VARCHAR(20);
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type, dropdown_options, is_active, is_required, group_key)
VALUES (1, 'finance.transactions.form', 'Tahsilat / Odeme', 'payment_method', 'Odeme Yontemi',
        'Tahsilat/odemenin hangi aracla yapildigi.', 'HEADER', 'DROPDOWN', 'NAKIT,KREDI_KARTI,HAVALE_EFT,CEK_SENET', true, false, NULL)
ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;

-- Fatura/Irsaliye adres alanlari: NUMBER (party_addresses.id referansi) - diger
-- foreign-key secim alanlari (customer_id, product_id vb.) ile ayni desen,
-- frontend'de dropdown olarak render edilir (bkz. SalesInvoiceFormPage.tsx).
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type, is_active, is_required)
VALUES (1, 'sales.invoices.form', 'Satis Faturasi', 'billing_address_id', 'Fatura Adresi',
        'Musterinin tanimli adreslerinden (Fatura/Her Ikisi tipinde) secilen fatura adresi.', 'HEADER', 'NUMBER', true, false)
ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;

INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type, is_active, is_required)
VALUES (1, 'sales.delivery_notes.form', 'Irsaliye Olusturma', 'shipping_address_id', 'Sevkiyat Adresi',
        'Carinin tanimli adreslerinden (Sevkiyat/Her Ikisi tipinde) secilen teslimat adresi.', 'HEADER', 'NUMBER', true, false)
ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;
