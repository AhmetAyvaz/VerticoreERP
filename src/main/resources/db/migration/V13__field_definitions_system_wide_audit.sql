-- =====================================================================
-- SISTEM GENELI field_definitions VE UI FORM TAM UYUM DENETIMI (Self-Healing Audit)
-- bkz. PROGRESS.md madde 33. Tum 11 ekran (95 satir) tek tek denetlendi;
-- bulgular ve gerekcesi asagida her blokta belgelenmistir.
-- =====================================================================

-- =====================================================================
-- KURAL 1: Servis / Otomatik Hesaplanan Alan Denetimi
-- customer_code/supplier_code hicbir zaman kullanici tarafindan girilmez -
-- DocumentNumberingService ile sunucu tarafinda otomatik uretilir (bkz.
-- CustomerController/SupplierController) ve zaten hicbir formda input
-- olarak render edilmiyor (dogrulandi). field_type=TEXT olmasi yanlis
-- sinyal veriyordu (Kurulum'da "kullanici TEXT girer" izlenimi) - is_locked
-- zaten V11'de dogru ayarlanmisti ama tip metadata'si yanlisti, duzeltiliyor.
-- Diger olasi adaylar (Fatura Toplami, KDV Tutari, Cari Bakiye) denetlendi:
-- bunlar field_definitions'ta HIC YER ALMIYOR (hicbir formda input olarak
-- sunulmuyorlar, yalnizca liste/detay ekranlarinda salt-okunur gosteriliyor)
-- - duzeltme gerektirmiyorlar.
-- =====================================================================
UPDATE field_definitions
SET field_type = 'READ_ONLY_STATUS'
WHERE company_id = 1
  AND field_key IN ('customer_code', 'supplier_code')
  AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form')
  AND is_deleted = false;

-- =====================================================================
-- KURAL 2: Mukerrer / Cakisan Kayit Temizligi
-- Tum ekranlarda (screen_key, lower(field_label)) bazinda mukerrerlik
-- taramasi yapildi. TEK eslesme bulundu: accounting.journal_entries.form'da
-- hem 'description' (HEADER, fis geneli aciklama) hem 'line_description'
-- (LINE_ITEM, satir bazli aciklama) "Aciklama" etiketini tasiyor - ancak bu
-- GERCEK bir mukerrerlik DEGIL, madde 30'da field_key catismasin diye
-- BILINCLI olarak ayrilmis iki farkli kavramdir (fis notu vs. satir notu).
-- Baska hicbir ekranda/field_key ciftinde mukerrerlik bulunmadi (madde 31/32'de
-- zaten temizlenen tckn_vergi_no/company_name mukerrerligi haric) - bu blokta
-- silinecek/pasife alinacak bir kayit YOKTUR.
-- =====================================================================

-- =====================================================================
-- KURAL 3: Veri Tipi ve Format Kisiti Dogrulamasi
-- IBAN: exact_length=26 uc ekranda da eksikti (format_pattern zaten
-- Musteri/Tedarikci'de vardi, finance.accounts.form'da IKISI DE eksikti).
-- VKN/TCKN (^[0-9]{10,11}$) ve Posta Kodu (exact_length=5) zaten V11'de
-- dogru tanimlanmisti - degisiklik gerekmiyor.
-- =====================================================================
UPDATE field_definitions
SET exact_length = 26
WHERE company_id = 1
  AND field_key = 'iban'
  AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form')
  AND is_deleted = false;

UPDATE field_definitions
SET exact_length = 26, format_pattern = '^TR[0-9]{24}$'
WHERE company_id = 1 AND screen_key = 'finance.accounts.form' AND field_key = 'iban' AND is_deleted = false;

-- Yuzdesel (KDV/iskonto/tevkifat) alanlar icin mantiksal sinir: %0-%100 disina
-- cikilamaz. iskonto_1 zaten daha siki bir is kuraliyla (max=20) sinirliydi
-- (bkz. SalesRuleValidationService.validateMaxDiscount, madde 28) - dokunulmadi.
-- Mevcut veride bu sinirlari asan tek bir kayit olmadigi psql ile dogrulandi.
UPDATE field_definitions
SET min_value = 0, max_value = 100
WHERE company_id = 1
  AND is_deleted = false
  AND (
    (screen_key IN ('sales.invoices.form', 'purchases.invoices.form', 'sales.van_sales.form') AND field_key = 'vat_rate')
    OR (screen_key = 'inventory.products.form' AND field_key IN ('purchase_vat_rate', 'sales_vat_rate'))
    OR (screen_key = 'sales.invoices.form' AND field_key IN ('iskonto_2', 'tevkifat'))
  );

-- =====================================================================
-- KURAL 4: Kurulum Ekrani UX & Metin Standartlastirmasi
-- Denetimde 95 satirin 74'unde description bos bulundu - hepsine anlasilir
-- Turkce aciklama eklendi (asagida ekran/alan bazinda).
-- =====================================================================
UPDATE field_definitions AS fd
SET description = v.description
FROM (VALUES
    ('accounting.journal_entries.form', 'description', 'Yevmiye fisinin genel aciklamasi/notu.'),
    ('accounting.journal_entries.form', 'entry_date', 'Yevmiye fisinin muhasebe tarihi.'),
    ('accounting.journal_entries.form', 'account_code', 'Tekduzen Hesap Plani''na (TDHP) gore borc/alacak kaydinin islenecegi hesap kodu.'),
    ('accounting.journal_entries.form', 'credit', 'Bu muhasebe satirinin alacak tutari.'),
    ('accounting.journal_entries.form', 'debit', 'Bu muhasebe satirinin borc tutari.'),
    ('accounting.journal_entries.form', 'line_description', 'Bu muhasebe satirina ozel aciklama (fis geneli aciklamadan farkli).'),

    ('finance.accounts.form', 'account_code', 'Tekduzen Hesap Plani''na (TDHP) gore bu kasa/banka hesabinin muhasebe kodu (orn. 100.01).'),
    ('finance.accounts.form', 'account_name', 'Kasa veya banka hesabinin goruntulenen adi.'),
    ('finance.accounts.form', 'account_type', 'Hesabin Kasa mi yoksa Banka hesabi mi oldugunu belirler.'),
    ('finance.accounts.form', 'bank_name', 'Hesabin bagli oldugu banka adi (Banka tipi hesaplarda kullanilir).'),
    ('finance.accounts.form', 'iban', 'Banka hesabinin 26 haneli, TR ile baslayan IBAN numarasi.'),

    ('finance.transactions.form', 'cash_bank_account_id', 'Tahsilat/odemenin islendigi kasa veya banka hesabi.'),
    ('finance.transactions.form', 'party_id', 'Tahsilat/odemenin ait oldugu musteri veya tedarikci cari kaydi.'),
    ('finance.transactions.form', 'party_type', 'Cari kaydin Musteri mi yoksa Tedarikci mi oldugunu belirler.'),
    ('finance.transactions.form', 'payment_date', 'Tahsilat veya odemenin gerceklestigi tarih.'),
    ('finance.transactions.form', 'payment_type', 'Islemin Tahsilat mi yoksa Odeme mi oldugunu belirler.'),
    ('finance.transactions.form', 'tutar', 'Tahsil edilen veya odenen tutar.'),

    ('inventory.products.form', 'critical_stock_level', 'Stok bu seviyenin altina dustugunde uyari/rapor tetiklenir.'),
    ('inventory.products.form', 'product_name', 'Urunun goruntulenen adi.'),
    ('inventory.products.form', 'product_type', 'Urunun Ticari Mal, Hammadde, Yari Mamul ya da Hizmet turunden hangisi oldugunu belirler.'),
    ('inventory.products.form', 'purchase_price', 'Urunun tedarikciden alis birim fiyati (KDV haric).'),
    ('inventory.products.form', 'purchase_vat_rate', 'Alis islemlerinde uygulanacak KDV orani (%).'),
    ('inventory.products.form', 'raf_lokasyon_kodu', 'Urunun depodaki fiziksel raf/lokasyon kodu.'),
    ('inventory.products.form', 'sales_price', 'Urunun musteriye satis birim fiyati (KDV haric).'),
    ('inventory.products.form', 'sales_vat_rate', 'Satis islemlerinde uygulanacak KDV orani (%).'),
    ('inventory.products.form', 'unit', 'Urunun stok/satis birimi (orn. ADET, KG, LT).'),

    ('purchases.invoices.form', 'contract_number', 'Faturanin dayandigi sozlesme numarasi (varsa).'),
    ('purchases.invoices.form', 'order_number', 'Faturanin dayandigi siparis numarasi (varsa).'),
    ('purchases.invoices.form', 'supplier_id', 'Faturanin kesildigi tedarikci cari kaydi.'),
    ('purchases.invoices.form', 'waybill_number', 'Faturanin dayanagi olan irsaliye numarasi (varsa).'),
    ('purchases.invoices.form', 'product_id', 'Fatura kaleminde yer alan urun.'),
    ('purchases.invoices.form', 'quantity', 'Urunun fatura kalemindeki miktari.'),
    ('purchases.invoices.form', 'unit_price', 'Urunun bu kalemdeki birim alis fiyati (KDV haric).'),
    ('purchases.invoices.form', 'vat_rate', 'Bu kalem icin uygulanan KDV orani (%).'),

    ('purchases.suppliers.form', 'company_name', 'Tedarikcinin resmi ticaret unvani.'),
    ('purchases.suppliers.form', 'iban', 'Tedarikciye odeme yapilacak banka hesabinin 26 haneli, TR ile baslayan IBAN numarasi.'),
    ('purchases.suppliers.form', 'phone', 'Tedarikcinin iletisim telefon numarasi.'),
    ('purchases.suppliers.form', 'postal_code', 'Fatura adresinin 5 haneli posta kodu.'),
    ('purchases.suppliers.form', 'tax_number', 'Tedarikcinin 10 haneli Vergi Kimlik Numarasi (VKN) ya da 11 haneli TC Kimlik Numarasi (TCKN).'),

    ('sales.customers.form', 'company_name', 'Musterinin resmi ticaret unvani ya da bireysel musteride adi-soyadi.'),
    ('sales.customers.form', 'phone', 'Musterinin iletisim telefon numarasi.'),
    ('sales.customers.form', 'plasiyer_kodu', 'Bu musteriden sorumlu plasiyerin/satis temsilcisinin kodu.'),
    ('sales.customers.form', 'postal_code', 'Fatura adresinin 5 haneli posta kodu.'),
    ('sales.customers.form', 'risk_limiti', 'Musteriye acik hesap/vadeli satista tanimlanan azami bakiye (risk) siniri.'),
    ('sales.customers.form', 'tax_number', 'Musterinin 10 haneli Vergi Kimlik Numarasi (VKN) ya da 11 haneli TC Kimlik Numarasi (TCKN).'),

    ('sales.delivery_notes.form', 'delivery_date', 'Irsaliyenin duzenlendigi/sevkiyat tarihi.'),
    ('sales.delivery_notes.form', 'party_id', 'Irsaliyenin kesildigi musteri cari kaydi.'),
    ('sales.delivery_notes.form', 'warehouse_id', 'Urunlerin sevk edildigi depo.'),
    ('sales.delivery_notes.form', 'product_id', 'Irsaliye kaleminde yer alan urun.'),
    ('sales.delivery_notes.form', 'quantity', 'Urunun irsaliye kalemindeki sevk miktari.'),
    ('sales.delivery_notes.form', 'unit_price', 'Urunun bu kalemdeki birim fiyati (bilgi amaclidir, irsaliye tutar/KDV icermez).'),

    ('sales.invoices.form', 'arac_plakasi', 'Sevkiyati yapan aracin plaka numarasi.'),
    ('sales.invoices.form', 'contract_number', 'Faturanin dayandigi sozlesme numarasi (varsa).'),
    ('sales.invoices.form', 'customer_id', 'Faturanin kesildigi musteri cari kaydi.'),
    ('sales.invoices.form', 'order_number', 'Faturanin dayandigi siparis numarasi (varsa).'),
    ('sales.invoices.form', 'payment_type', 'Faturanin Pesin mi yoksa Vadeli mi oldugunu belirler.'),
    ('sales.invoices.form', 'surucu_adi', 'Sevkiyati yapan aracin surucusunun adi.'),
    ('sales.invoices.form', 'tasiyici_firma', 'Sevkiyati gerceklestiren nakliye/tasiyici firma adi.'),
    ('sales.invoices.form', 'waybill_number', 'Faturanin dayanagi olan irsaliye numarasi (varsa).'),
    ('sales.invoices.form', 'iskonto_1', 'Kalem uzerine uygulanan birinci sira iskonto orani (%), en fazla 20.'),
    ('sales.invoices.form', 'iskonto_2', 'Kalem uzerine iskonto_1''den sonra uygulanan ikinci sira iskonto orani (%).'),
    ('sales.invoices.form', 'product_id', 'Fatura kaleminde yer alan urun.'),
    ('sales.invoices.form', 'quantity', 'Urunun fatura kalemindeki miktari.'),
    ('sales.invoices.form', 'tevkifat', 'Kalem icin uygulanan KDV tevkifat orani (%) (varsa).'),
    ('sales.invoices.form', 'unit_price', 'Urunun bu kalemdeki birim satis fiyati (KDV haric).'),
    ('sales.invoices.form', 'vat_rate', 'Bu kalem icin uygulanan KDV orani (%).'),

    ('sales.van_sales.form', 'customer_id', 'Sicak satisin yapildigi musteri cari kaydi (varsa).'),
    ('sales.van_sales.form', 'vehicle_id', 'Satisin gerceklestigi arac/sanal depo.'),
    ('sales.van_sales.form', 'product_id', 'Sicak satis kaleminde yer alan urun.'),
    ('sales.van_sales.form', 'quantity', 'Urunun sicak satis kalemindeki miktari.'),
    ('sales.van_sales.form', 'unit_price', 'Urunun bu kalemdeki birim satis fiyati.'),
    ('sales.van_sales.form', 'vat_rate', 'Bu kalem icin uygulanan KDV orani (%).'),

    ('sales.vehicles.form', 'plate_number', 'Aracin plaka numarasi.'),
    ('sales.vehicles.form', 'warehouse_id', 'Arac icin tanimlanan sanal/hareketli depo kaydi.')
) AS v(screen_key, field_key, description)
WHERE fd.company_id = 1
  AND fd.screen_key = v.screen_key
  AND fd.field_key = v.field_key
  AND fd.is_deleted = false;

-- =====================================================================
-- KURAL 5: UI Form Entegrasyonu ve Kapsam (HEADER vs LINE_ITEM)
-- Tum 11 ekranin field_definitions HEADER/LINE_ITEM satirlari, ilgili React
-- form bileseninin isFieldActive() cagirdigi field_key kumesiyle birebir
-- karsilastirildi (grep + psql capraz kontrolu). 10 ekran zaten tam 1:1
-- eslesiyordu. TEK sapma bulundu ve DUZELTILDI (bu migration'in degil, es
-- zamanli kod degisikliginin konusu): CustomerForm.tsx / SupplierForm.tsx
-- 'is_efaktura_user' yerine yanlislikla 'is_efatura_user' (eksik 'k')
-- okuyordu - useFieldDefinitions.isFieldActive bulamayinca guvenli
-- varsayilana (true) dusuyordu, yani Kurulum'dan bu alanin Aktif=Hayir
-- yapilmasi formda HICBIR ETKI YARATMIYORDU. Bu DB'de duzeltilecek bir sey
-- degil, CustomerForm.tsx/SupplierForm.tsx'teki field_key referansi
-- duzeltildi (bkz. commit).
-- =====================================================================
