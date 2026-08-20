-- =====================================================================
-- MUSTERI/TEDARIKCI GRID'INDE ISTENEN EK ALANLAR
-- bkz. PROGRESS.md madde 36. Gelismis DataGrid'de (Musteri/Tedarikci
-- listeleri) istenen kolonlarin bir kismi (Para Birimi, Odeme Vadesi,
-- Musteri Grubu/Tedarikci Kategorisi, Ozel Kod, ABC Sinifi, Teslimat
-- Suresi, Sorumlu) icin gercek bir veri kaynagi yoktu - bu migration
-- bu alanlar icin nullable kolonlar + field_definitions satirlari ekler.
-- "Kullanilabilir Limit" (riskLimit - balance) ve "Son Islem Tarihi"
-- (fatura tarihlerinden turetilir, ilgili repository'de gruplu sorgu ile
-- hesaplanir) icin YENI KOLON EKLENMEDI - bunlar hesaplanan (computed)
-- degerler, ayri depolama gerektirmiyor.
-- Tedarikci'de musterideki risk_limit'in karsiligi hic yoktu (denetimde
-- bulundu) - "Risk Limit / Teminat" kolonu icin credit_limit eklendi.
-- =====================================================================
ALTER TABLE customers ADD COLUMN currency VARCHAR(3) DEFAULT 'TRY';
ALTER TABLE customers ADD COLUMN payment_term_days INTEGER;
ALTER TABLE customers ADD COLUMN customer_group VARCHAR(100);
ALTER TABLE customers ADD COLUMN special_code VARCHAR(50);

ALTER TABLE suppliers ADD COLUMN currency VARCHAR(3) DEFAULT 'TRY';
ALTER TABLE suppliers ADD COLUMN payment_term_days INTEGER;
ALTER TABLE suppliers ADD COLUMN supplier_category VARCHAR(100);
ALTER TABLE suppliers ADD COLUMN special_code VARCHAR(50);
ALTER TABLE suppliers ADD COLUMN abc_class VARCHAR(1);
ALTER TABLE suppliers ADD COLUMN lead_time_days INTEGER;
ALTER TABLE suppliers ADD COLUMN purchasing_owner VARCHAR(100);
ALTER TABLE suppliers ADD COLUMN credit_limit DECIMAL(18,2);

INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type, dropdown_options, is_active, is_required, group_key)
VALUES
(1, 'sales.customers.form', 'Musteri Tanimlama', 'currency', 'Para Birimi',
 'Musteriyle islemlerin tutulacagi para birimi.', 'HEADER', 'DROPDOWN', 'TRY,USD,EUR,GBP', true, false, 'FINANCE'),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'payment_term_days', 'Odeme Vadesi (Gun)',
 'Fatura tarihinden itibaren taninan standart odeme vadesi (gun).', 'HEADER', 'NUMBER', NULL, true, false, 'FINANCE'),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'customer_group', 'Musteri Grubu',
 'Raporlama/segmentasyon icin musteri grubu (serbest metin).', 'HEADER', 'TEXT', NULL, true, false, 'GENERAL'),
(1, 'sales.customers.form', 'Musteri Tanimlama', 'special_code', 'Ozel Kod',
 'Entegrasyon/raporlama icin serbest kullanimli ozel kod.', 'HEADER', 'TEXT', NULL, true, false, 'GENERAL'),

(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'currency', 'Para Birimi',
 'Tedarikciyle islemlerin tutulacagi para birimi.', 'HEADER', 'DROPDOWN', 'TRY,USD,EUR,GBP', true, false, 'FINANCE'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'payment_term_days', 'Odeme Vadesi (Gun)',
 'Fatura tarihinden itibaren taninan standart odeme vadesi (gun).', 'HEADER', 'NUMBER', NULL, true, false, 'FINANCE'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'special_code', 'Ozel Kod',
 'Entegrasyon/raporlama icin serbest kullanimli ozel kod.', 'HEADER', 'TEXT', NULL, true, false, 'GENERAL'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'supplier_category', 'Kategori / Sektor',
 'Tedarikcinin faaliyet kategorisi/sektoru.', 'HEADER', 'TEXT', NULL, true, false, 'PURCHASING'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'abc_class', 'ABC Sinifi',
 'Tedarikci onem/hacim siniflandirmasi (A: kritik, B: orta, C: dusuk).', 'HEADER', 'DROPDOWN', 'A,B,C', true, false, 'PURCHASING'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'lead_time_days', 'Teslimat Suresi (Gun)',
 'Siparisten teslimata kadar gecen ortalama sure (gun) - Lead Time.', 'HEADER', 'NUMBER', NULL, true, false, 'PURCHASING'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'purchasing_owner', 'Satin Alma Sorumlusu',
 'Bu tedarikciden sorumlu satin alma personeli.', 'HEADER', 'TEXT', NULL, true, false, 'PURCHASING'),
(1, 'purchases.suppliers.form', 'Tedarikci Tanimlama', 'credit_limit', 'Risk Limiti / Teminat',
 'Bu tedarikciye acik hesapta tanimlanan azami bakiye (risk) siniri.', 'HEADER', 'NUMBER', NULL, true, false, 'FINANCE')
ON CONFLICT (company_id, screen_key, field_key) DO NOTHING;
