-- =====================================================================
-- ALAN TANIMLARI DENETIMI (Audit & Sync) - kod tabaninda gercekten var
-- olan form alanlarinin field_definitions'ta hic karsiligi yoktu (orn.
-- Musteri Tanimlama'da "Ticari Unvan" fiziksel alani DB'de tanimli
-- degildi). Bu migration, UI'daki HER form alanini (salt-okunur/
-- hesaplanan alanlar ve "Aktif" durum toggle'i haric) field_definitions'a
-- ekler - 11 ekran taranip UI ile DB birebir esitlendi (bkz. PROGRESS.md
-- madde 30, denetim raporu).
--
-- field_type=DROPDOWN olan satirlarda dropdown_options, formdaki <select>
-- elemanininin GERCEK value'lariyla (gorunen etiket degil) birebir
-- ayni (orn. PaymentType icin "CASH,CREDIT", gorunen etiketler "Pesin"/
-- "Vadeli").
--
-- "Sistem kritik" alanlar (Ticari Unvan, Urun Adi, Fatura Tarihi vb.)
-- is_required=true olarak eklendi VE gercek formlara (useFieldDefinitions)
-- baglandi - bir Kurulum kullanicisi bu alanlari Aktif=Hayir yaparsa
-- formdan gercekten kaybolur (kullanicinin bilincli tercihi, bkz.
-- PROGRESS.md madde 30). Varsayilan tohum verisi is_active=true kaldigi
-- surece davranista degisiklik olmaz.
--
-- BULUNAN GERCEK HATA (bu denetim sirasinda ortaya cikti): V8'de seed
-- edilen finance.transactions.form/tutar satirinin max_value'su 0 idi -
-- bu deger eski system_parameters (FIN_MAX_CASH_DAILY_LIMIT) dunyasinda
-- "0 = sinirsiz" ozel anlamina geliyordu, ama field_definitions.max_value
-- boyle bir "0=sinirsiz" ozel durumunu TANIMAZ, degeri LITERAL bir ust
-- sinir olarak yorumlar (FieldDefinitionValidationService.validateNumber).
-- Bu satir simdiye kadar hicbir formda okunmadigi icin etkisizdi (bkz.
-- PROGRESS.md madde 29); bu denetimde PaymentFormPage.tsx ilk kez
-- field_definitions'a baglandigi icin, duzeltilmeden birakilsaydi HER
-- pozitif tahsilat/odeme tutari "en fazla 0 olabilir" hatasiyla
-- reddedilirdi. max_value NULL'a (sinirsiz) cekilerek duzeltildi.
-- =====================================================================
UPDATE field_definitions
SET max_value = NULL
WHERE company_id = 1 AND screen_key = 'finance.transactions.form' AND field_key = 'tutar' AND max_value = 0;

INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, field_scope, field_type, dropdown_options, is_active, is_required, max_value) VALUES

-- sales.customers.form: eksik olan tek alan (Ticari Unvan)
(1, 'sales.customers.form', 'Musteri Tanimlama', 'company_name', 'Ticari Unvan', 'HEADER', 'TEXT', NULL, true, true, NULL),

-- sales.invoices.form: HEADER (Musteri, Odeme Tipi) + LINE_ITEM (Urun, Miktar, Birim Fiyat, KDV %)
(1, 'sales.invoices.form', 'Satis Faturasi', 'customer_id', 'Musteri', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'payment_type', 'Odeme Tipi', 'HEADER', 'DROPDOWN', 'CASH,CREDIT', true, false, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'product_id', 'Urun', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'quantity', 'Miktar', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'unit_price', 'Birim Fiyat', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.invoices.form', 'Satis Faturasi', 'vat_rate', 'KDV %', 'LINE_ITEM', 'NUMBER', NULL, true, false, NULL),

-- sales.delivery_notes.form: HEADER (Musteri, Depo, Tarih) + LINE_ITEM (Urun, Miktar, Birim Fiyat)
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma (Satis)', 'party_id', 'Musteri', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma (Satis)', 'warehouse_id', 'Depo', 'HEADER', 'NUMBER', NULL, true, false, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma (Satis)', 'delivery_date', 'Tarih', 'HEADER', 'DATE', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma (Satis)', 'product_id', 'Urun', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma (Satis)', 'quantity', 'Miktar', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma (Satis)', 'unit_price', 'Birim Fiyat', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),

-- sales.vehicles.form: Plaka + Sanal Depo
(1, 'sales.vehicles.form', 'Arac/Rota Tanimlama', 'plate_number', 'Plaka', 'HEADER', 'TEXT', NULL, true, true, NULL),
(1, 'sales.vehicles.form', 'Arac/Rota Tanimlama', 'warehouse_id', 'Sanal Depo', 'HEADER', 'NUMBER', NULL, true, true, NULL),

-- sales.van_sales.form: HEADER (Arac, Musteri) + LINE_ITEM (Urun, Miktar, Fiyat, KDV %)
(1, 'sales.van_sales.form', 'Sicak Satis', 'vehicle_id', 'Arac', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.van_sales.form', 'Sicak Satis', 'customer_id', 'Musteri', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.van_sales.form', 'Sicak Satis', 'product_id', 'Urun', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.van_sales.form', 'Sicak Satis', 'quantity', 'Miktar', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'sales.van_sales.form', 'Sicak Satis', 'unit_price', 'Fiyat', 'LINE_ITEM', 'NUMBER', NULL, true, false, NULL),
(1, 'sales.van_sales.form', 'Sicak Satis', 'vat_rate', 'KDV %', 'LINE_ITEM', 'NUMBER', NULL, true, false, NULL),

-- purchases.suppliers.form: Ticari Unvan, Vergi No eksikti (IBAN zaten vardi)
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'company_name', 'Ticari Unvan', 'HEADER', 'TEXT', NULL, true, true, NULL),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'tax_number', 'Vergi No', 'HEADER', 'TEXT', NULL, true, false, NULL),

-- purchases.invoices.form: HEADER (Tedarikci) + LINE_ITEM (Urun, Miktar, Birim Fiyat, KDV %)
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'supplier_id', 'Tedarikci', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'product_id', 'Urun', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'quantity', 'Miktar', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'unit_price', 'Birim Fiyat', 'LINE_ITEM', 'NUMBER', NULL, true, true, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'vat_rate', 'KDV %', 'LINE_ITEM', 'NUMBER', NULL, true, false, NULL),

-- inventory.products.form: Raf/Lokasyon Kodu haric hepsi eksikti
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'product_name', 'Urun Adi', 'HEADER', 'TEXT', NULL, true, true, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'product_type', 'Urun Tipi', 'HEADER', 'DROPDOWN', 'TICARI_MAL,HAMMADDE,YARI_MAMUL,HIZMET', true, false, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'unit', 'Birim', 'HEADER', 'TEXT', NULL, true, false, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'purchase_price', 'Alis Fiyati', 'HEADER', 'NUMBER', NULL, true, false, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'sales_price', 'Satis Fiyati', 'HEADER', 'NUMBER', NULL, true, false, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'purchase_vat_rate', 'Alis KDV %', 'HEADER', 'NUMBER', NULL, true, false, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'sales_vat_rate', 'Satis KDV %', 'HEADER', 'NUMBER', NULL, true, false, NULL),
(1, 'inventory.products.form', 'Urun Karti Tanimlama', 'critical_stock_level', 'Kritik Stok Seviyesi', 'HEADER', 'NUMBER', NULL, true, false, NULL),

-- finance.accounts.form: hicbir alan yoktu
(1, 'finance.accounts.form', 'Kasa/Banka Kart Tanimlama', 'account_name', 'Hesap Adi', 'HEADER', 'TEXT', NULL, true, true, NULL),
(1, 'finance.accounts.form', 'Kasa/Banka Kart Tanimlama', 'account_type', 'Hesap Tipi', 'HEADER', 'DROPDOWN', 'KASA,BANKA', true, true, NULL),
(1, 'finance.accounts.form', 'Kasa/Banka Kart Tanimlama', 'bank_name', 'Banka Adi', 'HEADER', 'TEXT', NULL, true, false, NULL),
(1, 'finance.accounts.form', 'Kasa/Banka Kart Tanimlama', 'iban', 'IBAN', 'HEADER', 'TEXT', NULL, true, false, NULL),
(1, 'finance.accounts.form', 'Kasa/Banka Kart Tanimlama', 'account_code', 'TDHP Hesap Kodu', 'HEADER', 'TEXT', NULL, true, false, NULL),

-- finance.transactions.form: Tutar zaten vardi (V8), digerleri eksikti
(1, 'finance.transactions.form', 'Tahsilat/Odeme Girisi', 'payment_type', 'Islem Tipi', 'HEADER', 'DROPDOWN', 'TAHSILAT,ODEME', true, true, NULL),
(1, 'finance.transactions.form', 'Tahsilat/Odeme Girisi', 'party_type', 'Cari Tipi', 'HEADER', 'DROPDOWN', 'CUSTOMER,SUPPLIER', true, true, NULL),
(1, 'finance.transactions.form', 'Tahsilat/Odeme Girisi', 'party_id', 'Cari', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'finance.transactions.form', 'Tahsilat/Odeme Girisi', 'cash_bank_account_id', 'Kasa/Banka Hesabi', 'HEADER', 'NUMBER', NULL, true, true, NULL),
(1, 'finance.transactions.form', 'Tahsilat/Odeme Girisi', 'payment_date', 'Tarih', 'HEADER', 'DATE', NULL, true, true, NULL),

-- accounting.journal_entries.form: HEADER (Tarih, Aciklama) + LINE_ITEM (Hesap Kodu, Aciklama, Borc, Alacak)
(1, 'accounting.journal_entries.form', 'Yevmiye Fisi Olusturma', 'entry_date', 'Tarih', 'HEADER', 'DATE', NULL, true, true, NULL),
(1, 'accounting.journal_entries.form', 'Yevmiye Fisi Olusturma', 'description', 'Aciklama', 'HEADER', 'TEXT', NULL, true, false, NULL),
(1, 'accounting.journal_entries.form', 'Yevmiye Fisi Olusturma', 'account_code', 'Hesap Kodu', 'LINE_ITEM', 'TEXT', NULL, true, true, NULL),
(1, 'accounting.journal_entries.form', 'Yevmiye Fisi Olusturma', 'line_description', 'Aciklama', 'LINE_ITEM', 'TEXT', NULL, true, false, NULL),
(1, 'accounting.journal_entries.form', 'Yevmiye Fisi Olusturma', 'debit', 'Borc', 'LINE_ITEM', 'NUMBER', NULL, true, false, NULL),
(1, 'accounting.journal_entries.form', 'Yevmiye Fisi Olusturma', 'credit', 'Alacak', 'LINE_ITEM', 'NUMBER', NULL, true, false, NULL)

ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;
