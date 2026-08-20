-- =====================================================================
-- e-FATURA/e-ARSIV VE YASAL MUHASEBE ALANLARI
-- bkz. PROGRESS.md madde 31. Musteri (sales.customers.form), Tedarikci
-- (purchases.suppliers.form) ve Fatura (sales.invoices.form,
-- purchases.invoices.form) ekranlarina GIB-uyumlu/yasal alanlar eklenir.
--
-- KAPSAM KARARI (kullaniciyla teyit edildi): Bu migration yalnizca veri
-- modeli + Kurulum gorunurlugu seviyesindedir (serp-spec.md SS0.1'deki
-- "e-Fatura/e-Arsiv Faz 1'de sadece altyapi" siniriyla tutarli) - gercek
-- e-Fatura/e-Arsiv API entegrasyonu/gonderimi PROGRESS.md'de Faz 2 kapsam
-- disi olarak kalmaya devam eder, bu migration'a dahil degildir.
--
-- YENI field_definitions KOLONLARI:
--   is_locked                  - true ise Kurulum ekranindan (API veya
--                                 UI) is_active DEGISTIRILEMEZ. Sadece
--                                 migration ile SET edilir, Ekle/Duzenle
--                                 formundan ayarlanamaz (bkz. FieldDefi-
--                                 nitionController). "Sistem korumali"
--                                 yasal alanlar icin (madde 31, A.1).
--   conditional_on_field_key   - doluysa, bu alanin ETKIN zorunlulugu
--                                 baska bir alanin (ayni ekrandaki) DEGER
--                                 UZUNLUGUNA gore hesaplanir (statik
--                                 is_required'in yerine gecer). Ornek:
--                                 tax_office.conditional_on_field_key =
--                                 'tax_number' - Bireysel/Kurumsal VKN/
--                                 TCKN ayrimi (madde 31, madde 4.2).
--   conditional_length_required - referans alanin deger uzunlugu bu
--                                 sayiya ESITSE etkin zorunluluk true,
--                                 degilse false olur. Referans alan bos/
--                                 tanimsizsa statik is_required'e
--                                 dusulur (bkz. FieldDefinitionValida-
--                                 tionService.effectiveRequired).
--   description                 - field_definitions'ta hic yoktu; Kurulum
--                                 "Alan Ayarlari" tablosunda field_label
--                                 (Parametre Adi) yaninda ayri bir "Aciklama"
--                                 sutunu olarak gosterilir - system_
--                                 parameters'taki description ile ayni rolde.
-- =====================================================================
ALTER TABLE field_definitions ADD COLUMN is_locked BOOLEAN DEFAULT FALSE;
ALTER TABLE field_definitions ADD COLUMN conditional_on_field_key VARCHAR(100);
ALTER TABLE field_definitions ADD COLUMN conditional_length_required INTEGER;
ALTER TABLE field_definitions ADD COLUMN description TEXT;

-- Musteri/Tedarikci: GIB-uyumlu adres bileseni + e-Fatura/iletisim kolonlari.
ALTER TABLE customers ADD COLUMN tax_office VARCHAR(100);
ALTER TABLE customers ADD COLUMN country VARCHAR(100);
ALTER TABLE customers ADD COLUMN city VARCHAR(100);
ALTER TABLE customers ADD COLUMN district VARCHAR(100);
ALTER TABLE customers ADD COLUMN full_address TEXT;
ALTER TABLE customers ADD COLUMN email VARCHAR(255);
ALTER TABLE customers ADD COLUMN phone VARCHAR(30);
ALTER TABLE customers ADD COLUMN iban VARCHAR(34);
ALTER TABLE customers ADD COLUMN postal_code VARCHAR(10);
ALTER TABLE customers ADD COLUMN is_efaktura_user BOOLEAN DEFAULT FALSE;

ALTER TABLE suppliers ADD COLUMN tax_office VARCHAR(100);
ALTER TABLE suppliers ADD COLUMN country VARCHAR(100);
ALTER TABLE suppliers ADD COLUMN city VARCHAR(100);
ALTER TABLE suppliers ADD COLUMN district VARCHAR(100);
ALTER TABLE suppliers ADD COLUMN full_address TEXT;
ALTER TABLE suppliers ADD COLUMN email VARCHAR(255);
ALTER TABLE suppliers ADD COLUMN phone VARCHAR(30);
ALTER TABLE suppliers ADD COLUMN postal_code VARCHAR(10);
ALTER TABLE suppliers ADD COLUMN is_efaktura_user BOOLEAN DEFAULT FALSE;
-- suppliers.iban zaten V1'de var.

-- Fatura Header (Satis + Satin Alma): e-Donusum + dayanak belge alanlari.
ALTER TABLE invoices ADD COLUMN invoice_profile VARCHAR(30);
ALTER TABLE invoices ADD COLUMN invoice_type VARCHAR(30);
ALTER TABLE invoices ADD COLUMN waybill_number VARCHAR(50);
ALTER TABLE invoices ADD COLUMN order_number VARCHAR(50);
ALTER TABLE invoices ADD COLUMN contract_number VARCHAR(50);

ALTER TABLE purchase_invoices ADD COLUMN invoice_profile VARCHAR(30);
ALTER TABLE purchase_invoices ADD COLUMN invoice_type VARCHAR(30);
ALTER TABLE purchase_invoices ADD COLUMN waybill_number VARCHAR(50);
ALTER TABLE purchase_invoices ADD COLUMN order_number VARCHAR(50);
ALTER TABLE purchase_invoices ADD COLUMN contract_number VARCHAR(50);

-- =====================================================================
-- Isim tutarliligi: sales.customers.form 'tckn_vergi_no' kullaniyordu,
-- purchases.suppliers.form 'tax_number' kullaniyordu - ayni kavram icin
-- iki farkli field_key vardi (bkz. PROGRESS.md madde 30 denetimi). Bu
-- gorev ikisini de "tax_number" ile hizalar; kod tarafinda CustomerForm.
-- tsx ve CustomerController.java'daki referanslar da guncellenir.
-- =====================================================================
UPDATE field_definitions
SET field_key = 'tax_number'
WHERE company_id = 1 AND screen_key = 'sales.customers.form' AND field_key = 'tckn_vergi_no';

-- YASAL ZORUNLU ALANLAR (Sistem Korumali - is_locked=true): company_name
-- zaten vardi (madde 30), simdi kilitleniyor + tax_number'a format_pattern
-- ekleniyor (VKN 10 / TCKN 11 hane).
UPDATE field_definitions
SET is_locked = true
WHERE company_id = 1 AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form') AND field_key = 'company_name';

UPDATE field_definitions
SET is_required = true, format_pattern = '^[0-9]{10,11}$', is_locked = true
WHERE company_id = 1 AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form') AND field_key = 'tax_number';

-- Tedarikci IBAN'ina TR + 24 hane format kisitini ekle (alan zaten vardi).
UPDATE field_definitions
SET format_pattern = '^TR[0-9]{24}$'
WHERE company_id = 1 AND screen_key = 'purchases.suppliers.form' AND field_key = 'iban';

INSERT INTO field_definitions (
    company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type,
    dropdown_options, is_active, is_required, is_locked, exact_length, format_pattern,
    conditional_on_field_key, conditional_length_required
) VALUES

-- --- sales.customers.form ---
(1, 'sales.customers.form', 'Musteri Tanimlama', 'tax_office', 'Vergi Dairesi',
 'Resmi faturalandirma icin cari kartin bagli oldugu vergi dairesi.', 'HEADER', 'TEXT', NULL,
 true, true, true, NULL, NULL, 'tax_number', 10),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'country', 'Ulke',
 'Fatura adresinin ulkesi (varsayilan: Turkiye).', 'HEADER', 'TEXT', NULL, true, true, true, NULL, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'city', 'Il',
 'Fatura adresinin ili.', 'HEADER', 'TEXT', NULL, true, true, true, NULL, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'district', 'Ilce',
 'Fatura adresinin ilcesi.', 'HEADER', 'TEXT', NULL, true, true, true, NULL, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'full_address', 'Acik Adres',
 'Mahalle, cadde, sokak ve kapi numarasi bilgilerini iceren acik adres.', 'HEADER', 'TEXT', NULL,
 true, true, true, NULL, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'is_efaktura_user', 'e-Fatura Mukellefi mi?',
 'Sorgulama servisinden gelen e-Fatura mukellefiyet durumu (Faz 1de salt-okunur, servis baglantisi Faz 2).',
 'HEADER', 'DROPDOWN', 'true,false', true, false, false, NULL, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'email', 'E-Posta Adresi',
 'e-Arsiv faturalarinin musteriye otomatik iletilebilmesi icin gerekli mail adresi.', 'HEADER', 'TEXT', NULL,
 true, false, false, NULL, '^[^@\s]+@[^@\s]+\.[^@\s]+$', NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'phone', 'Telefon Numarasi',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'iban', 'Banka IBAN Numarasi',
 'Fatura alt bilgisine basilabilecek 26 haneli TR ile baslayan IBAN.', 'HEADER', 'TEXT', NULL,
 true, false, false, NULL, '^TR[0-9]{24}$', NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'postal_code', 'Posta Kodu',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, 5, NULL, NULL, NULL),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'customer_code', 'Cari Kodu',
 'Otomatik olusturulan musteri kodu (SALES_CUST_AUTO_CODE_FORMAT).', 'HEADER', 'TEXT', NULL,
 true, true, true, NULL, NULL, NULL, NULL),

-- --- purchases.suppliers.form ---
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'tax_office', 'Vergi Dairesi',
 'Resmi faturalandirma icin cari kartin bagli oldugu vergi dairesi.', 'HEADER', 'TEXT', NULL,
 true, true, true, NULL, NULL, 'tax_number', 10),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'country', 'Ulke',
 'Fatura adresinin ulkesi (varsayilan: Turkiye).', 'HEADER', 'TEXT', NULL, true, true, true, NULL, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'city', 'Il',
 'Fatura adresinin ili.', 'HEADER', 'TEXT', NULL, true, true, true, NULL, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'district', 'Ilce',
 'Fatura adresinin ilcesi.', 'HEADER', 'TEXT', NULL, true, true, true, NULL, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'full_address', 'Acik Adres',
 'Mahalle, cadde, sokak ve kapi numarasi bilgilerini iceren acik adres.', 'HEADER', 'TEXT', NULL,
 true, true, true, NULL, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'is_efaktura_user', 'e-Fatura Mukellefi mi?',
 'Sorgulama servisinden gelen e-Fatura mukellefiyet durumu (Faz 1de salt-okunur, servis baglantisi Faz 2).',
 'HEADER', 'DROPDOWN', 'true,false', true, false, false, NULL, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'email', 'E-Posta Adresi',
 'e-Arsiv faturalarinin tedarikciye otomatik iletilebilmesi icin gerekli mail adresi.', 'HEADER', 'TEXT', NULL,
 true, false, false, NULL, '^[^@\s]+@[^@\s]+\.[^@\s]+$', NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'phone', 'Telefon Numarasi',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'postal_code', 'Posta Kodu',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, 5, NULL, NULL, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'supplier_code', 'Cari Kodu',
 'Otomatik olusturulan tedarikci kodu (PURCH_SUPP_AUTO_CODE_FORMAT).', 'HEADER', 'TEXT', NULL,
 true, true, true, NULL, NULL, NULL, NULL),

-- --- sales.invoices.form ---
(1, 'sales.invoices.form', 'Satis Faturasi', 'invoice_profile', 'Fatura Senaryosu',
 'TEMEL FATURA / TICARI FATURA secim alani.', 'HEADER', 'DROPDOWN', 'TEMEL_FATURA,TICARI_FATURA',
 true, true, false, NULL, NULL, NULL, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'invoice_type', 'Fatura Tipi',
 'SATIS, IADE, TEVKIFAT, ISTISNA vb. fatura turu secimi.', 'HEADER', 'DROPDOWN', 'SATIS,IADE,TEVKIFAT,ISTISNA',
 true, true, false, NULL, NULL, NULL, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'waybill_number', 'Dayanak Irsaliye No',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'order_number', 'Siparis No',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'contract_number', 'Sozlesme No',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),

-- --- purchases.invoices.form ---
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'invoice_profile', 'Fatura Senaryosu',
 'TEMEL FATURA / TICARI FATURA secim alani.', 'HEADER', 'DROPDOWN', 'TEMEL_FATURA,TICARI_FATURA',
 true, true, false, NULL, NULL, NULL, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'invoice_type', 'Fatura Tipi',
 'SATIS, IADE, TEVKIFAT, ISTISNA vb. fatura turu secimi.', 'HEADER', 'DROPDOWN', 'SATIS,IADE,TEVKIFAT,ISTISNA',
 true, true, false, NULL, NULL, NULL, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'waybill_number', 'Dayanak Irsaliye No',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'order_number', 'Siparis No',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'contract_number', 'Sozlesme No',
 NULL, 'HEADER', 'TEXT', NULL, true, false, false, NULL, NULL, NULL, NULL)

ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;

-- =====================================================================
-- SISTEM PARAMETRESI: nihai tuketici e-Arsiv faturalarinda TCKN
-- verilmediginde kullanilacak varsayilan deger. Kapsam notu: bu
-- migration yalnizca degeri Genel Ayarlar'da yonetilebilir hale getirir;
-- gercek e-Arsiv XML uretimi/gonderimi Faz 2 oldugu icin (yukaridaki
-- kapsam karari) bu deger su an yalnizca Sicak Satis/POS gibi musteri-
-- sizacak akislarda musteri kaydi olusturmak icin bir varsayilan TCKN
-- kaynagi olarak SalesInvoiceController'da kullanilir.
-- =====================================================================
INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic)
VALUES (1, 'SALES_DEFAULT_RETAIL_TCKN', '11111111111', 'STRING', 'SALES',
        'Nihai tuketici e-Arsiv faturalarinda TCKN verilmediginde kullanilacak varsayilan 11 haneli numara.', true)
ON CONFLICT (company_id, param_key) DO NOTHING;
