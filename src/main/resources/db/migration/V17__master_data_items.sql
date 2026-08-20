-- ============================================================================
-- V17 - "Sistem Tanimlamalari" (Master Data) modulu.
--
-- bkz. PROGRESS.md madde 38. Sistemdeki 8 dropdown alani (Musteri Grubu,
-- Tedarikci Grubu, Vergi Dairesi, Para Birimi, KDV Orani, Fatura Senaryosu,
-- Fatura Tipi, Odeme Tipi) su ana kadar field_definitions.dropdown_options
-- icinde SABIT/duz metin (orn. 'TRY,USD,EUR,GBP') olarak tutuluyordu -
-- degistirmek icin kod/migration gerekiyordu. Bu migration, bu 8 kategori
-- icin GERCEK, kullanicinin Kurulum ekranindan yonetebilecegi bir master
-- veri tablosu ekliyor.
--
-- Kritik Veri Guvenligi Kurali (gorevde acikca istendi): bu tabloda FIZIKSEL
-- SILME (DELETE) yoktur ve hicbir controller/servis bu satirlari DELETE
-- etmeyecek - yalnizca is_active (Aktif/Pasif) ile yonetilir. Pasife alinan
-- bir satir, YENI dropdown secimlerinde gizlenir ama gecmis fatura/cari
-- kayitlarindaki degerini (o kayit uzerinde saklanan duz metin/kod) hic
-- etkilemez - cunku tuketen tablolar (customers.currency, invoices.vat_rate
-- vb.) bu tabloya FK ile baglı DEGIL, kendi degerini bagimsiz saklar (asagida
-- aciklanan MASTER:<CATEGORY> sentinel deseniyle yalnizca DOGRULAMA/dropdown
-- kaynagi olarak kullanilir - field_definitions'daki mevcut "duz string
-- dropdown" mimarisiyle tutarli, FK'siz gevsek baglanma).
-- ============================================================================

CREATE TABLE master_data_items (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    category VARCHAR(30) NOT NULL,
    code VARCHAR(50),
    name VARCHAR(150) NOT NULL,
    -- extra_text: kategoriye gore anlami degisir (Vergi Dairesi->Il, Para
    -- Birimi->Sembol). Jenerik tek kolon - 8 ayri tablo yerine tek, mevcut
    -- field_definitions/system_parameters ile tutarli parametrik desen.
    extra_text VARCHAR(150),
    is_active BOOLEAN NOT NULL DEFAULT true,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE INDEX idx_master_data_items_company_category ON master_data_items (company_id, category, is_active);

INSERT INTO master_data_items (company_id, category, code, name, extra_text, display_order) VALUES
-- --- Musteri Gruplari (yeni - alan daha once serbest metindi, gercek veri
--     hic yoktu; ERP'de yaygin kullanilan baslangic segmentleri seed edildi) ---
(1, 'CUSTOMER_GROUP', NULL, 'KURUMSAL', NULL, 1),
(1, 'CUSTOMER_GROUP', NULL, 'BIREYSEL', NULL, 2),
(1, 'CUSTOMER_GROUP', NULL, 'BAYI', NULL, 3),
(1, 'CUSTOMER_GROUP', NULL, 'PERAKENDE', NULL, 4),

-- --- Tedarikci Gruplari (yeni - ayni gerekce) ---
(1, 'SUPPLIER_GROUP', NULL, 'YERLI URETICI', NULL, 1),
(1, 'SUPPLIER_GROUP', NULL, 'ITHALATCI', NULL, 2),
(1, 'SUPPLIER_GROUP', NULL, 'DAGITICI', NULL, 3),
(1, 'SUPPLIER_GROUP', NULL, 'HIZMET SAGLAYICI', NULL, 4),

-- --- Vergi Daireleri: GIB resmi kodu Faz 1'de bilinen/dogrulanmis bir
--     kaynaktan seed EDILMEDI (yanlis kod, e-Fatura entegrasyonunda gercek
--     bir hataya yol acar - bkz. V14 il/ilce verisindeki "dogrulama onerisi"
--     ile ayni ihtiyat ilkesi). Yalnizca gercek/bilinen vergi dairesi
--     adlari + il ile, kod alani BOS baslatildi; gercek GIB kodu Kurulum
--     ekranindan (bu migration'in ekledigi CRUD ile) admin tarafindan
--     girilmelidir. Bu, alanin "e-Fatura uyumu icin zorunlu" olarak
--     isaretlenmis olmasiyla CELISMEZ - zorunluluk admin veri girisi
--     asamasinda gecerlidir, sahte veri uretilmemistir.
(1, 'TAX_OFFICE', NULL, 'Kadikoy Vergi Dairesi', 'Istanbul', 1),
(1, 'TAX_OFFICE', NULL, 'Besiktas Vergi Dairesi', 'Istanbul', 2),
(1, 'TAX_OFFICE', NULL, 'Bogazici Kurumlar Vergi Dairesi', 'Istanbul', 3),
(1, 'TAX_OFFICE', NULL, 'Cankaya Vergi Dairesi', 'Ankara', 4),
(1, 'TAX_OFFICE', NULL, 'Kizilay Vergi Dairesi', 'Ankara', 5),
(1, 'TAX_OFFICE', NULL, 'Konak Vergi Dairesi', 'Izmir', 6),
(1, 'TAX_OFFICE', NULL, 'Bornova Vergi Dairesi', 'Izmir', 7),
(1, 'TAX_OFFICE', NULL, 'Osmangazi Vergi Dairesi', 'Bursa', 8),

-- --- Para Birimleri: mevcut dropdown_options='TRY,USD,EUR,GBP' ile birebir
--     (ISO 4217 kodu + sembol, fabrikasyon degil, standart veri) ---
(1, 'CURRENCY', 'TRY', 'Turk Lirasi', '₺', 1),
(1, 'CURRENCY', 'USD', 'ABD Dolari', '$', 2),
(1, 'CURRENCY', 'EUR', 'Euro', '€', 3),
(1, 'CURRENCY', 'GBP', 'Ingiliz Sterlini', '£', 4),

-- --- KDV Oranlari: mevcut dropdown_options='0,1,10,20' ile birebir ---
(1, 'VAT_RATE', '0', '%0 (Istisna)', NULL, 1),
(1, 'VAT_RATE', '1', '%1 (Temel Gida)', NULL, 2),
(1, 'VAT_RATE', '10', '%10 (Indirimli Oran)', NULL, 3),
(1, 'VAT_RATE', '20', '%20 (Genel Oran)', NULL, 4),

-- --- Fatura Senaryolari: mevcut dropdown_options='TEMEL_FATURA,TICARI_FATURA' ---
(1, 'INVOICE_PROFILE', 'TEMEL_FATURA', 'Temel Fatura', NULL, 1),
(1, 'INVOICE_PROFILE', 'TICARI_FATURA', 'Ticari Fatura', NULL, 2),

-- --- Fatura Tipleri: mevcut dropdown_options='SATIS,IADE,TEVKIFAT,ISTISNA' ---
(1, 'INVOICE_TYPE', 'SATIS', 'Satis', NULL, 1),
(1, 'INVOICE_TYPE', 'IADE', 'Iade', NULL, 2),
(1, 'INVOICE_TYPE', 'TEVKIFAT', 'Tevkifat', NULL, 3),
(1, 'INVOICE_TYPE', 'ISTISNA', 'Istisna', NULL, 4),

-- --- Odeme Tipleri: finance.transactions.form'daki mevcut payment_method
--     dropdown_options='NAKIT,KREDI_KARTI,HAVALE_EFT,CEK_SENET' ile birebir
--     (gorev metnindeki ornek listede "Vadeli" geciyor ama sistemde gercekte
--     calisan/kod tarafindan tuketilen deger CEK_SENET - var olmayan bir
--     secenek eklemek yerine gercek/calisan degerlere sadik kalindi) ---
(1, 'PAYMENT_TYPE', 'NAKIT', 'Nakit', NULL, 1),
(1, 'PAYMENT_TYPE', 'KREDI_KARTI', 'Kredi Karti', NULL, 2),
(1, 'PAYMENT_TYPE', 'HAVALE_EFT', 'Havale/EFT', NULL, 3),
(1, 'PAYMENT_TYPE', 'CEK_SENET', 'Cek/Senet', NULL, 4);

-- ============================================================================
-- field_definitions.dropdown_options -> 'MASTER:<CATEGORY>' sentinel'ine
-- gecis. FieldDefinitionValidationService.validateDropdown ve frontend'deki
-- getFieldConstraints/useMasterData bu prefix'i gordugunde statik string'i
-- BOLMEK yerine master_data_items'tan CANLI aktif satirlari okur - boylece
-- Kurulum'dan yeni bir secenek eklendiginde (orn. yeni bir para birimi)
-- HEM dropdown HEM backend dogrulamasi otomatik guncel kalir (ayrica bir
-- field_definitions guncellemesi gerekmez).
-- ============================================================================

UPDATE field_definitions SET dropdown_options = 'MASTER:CURRENCY'
WHERE field_key = 'currency' AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form', 'finance.accounts.form');

UPDATE field_definitions
SET field_type = 'DROPDOWN', dropdown_options = 'MASTER:CUSTOMER_GROUP',
    description = 'Raporlama/segmentasyon icin musteri grubu (Sistem Tanimlamalari > Cari Tanimlari uzerinden yonetilir).'
WHERE field_key = 'customer_group' AND screen_key = 'sales.customers.form';

UPDATE field_definitions
SET field_type = 'DROPDOWN', dropdown_options = 'MASTER:SUPPLIER_GROUP',
    description = 'Tedarikcinin faaliyet kategorisi/sektoru (Sistem Tanimlamalari > Cari Tanimlari uzerinden yonetilir).'
WHERE field_key = 'supplier_category' AND screen_key = 'purchases.suppliers.form';

UPDATE field_definitions
SET field_type = 'DROPDOWN', dropdown_options = 'MASTER:TAX_OFFICE',
    description = 'Resmi faturalandirma icin cari kartin bagli oldugu vergi dairesi (Sistem Tanimlamalari > Finans & Vergi Tanimlari uzerinden yonetilir).'
WHERE field_key = 'tax_office' AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form');

UPDATE field_definitions SET dropdown_options = 'MASTER:VAT_RATE'
WHERE field_key IN ('vat_rate', 'purchase_vat_rate', 'sales_vat_rate');

UPDATE field_definitions SET dropdown_options = 'MASTER:INVOICE_PROFILE' WHERE field_key = 'invoice_profile';

UPDATE field_definitions SET dropdown_options = 'MASTER:INVOICE_TYPE' WHERE field_key = 'invoice_type';

UPDATE field_definitions SET dropdown_options = 'MASTER:PAYMENT_TYPE'
WHERE field_key = 'payment_method' AND screen_key = 'finance.transactions.form';
