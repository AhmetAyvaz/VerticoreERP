-- ============================================================================
-- V18 - Sidebar Menu Temizligi, Fatura/Irsaliye Modul Sadelestirmesi ve
-- Akilli Islemler (Actions) Mimarisi (bkz. PROGRESS.md madde 39).
--
-- Kapsam: (1) Fatura'ya Para Birimi + Not/Aciklama eklenir. (2) Kalem
-- iskontosu artik Yuzde YA DA Tutar (TL) olarak girilebilir (yeni
-- discount_amount kolonu, discount1/discount2 ile ayni satirda birlikte
-- kullanilmaz - frontend bir toggle ile hangisinin dolduruldugunu belirler).
-- (3) Irsaliyeye Fiili Sevk Tarihi/Saati (zorunlu), Arac Plakasi, Tasiyici
-- VKN eklenir (e-Irsaliye icin Faz 1 altyapisi - gercek e-Irsaliye entegrasyonu
-- Faz 2). Irsaliye kalemine Aciklama/Not eklenir. (4) Tasiyici Firma/Surucu
-- Adi/Arac Plakasi/Sozlesme No alanlari FATURA formundan (bu alanlar artik
-- Irsaliyenin konusu) kaldirilir - is_active=false + is_locked=true ile,
-- veri kaybi olmadan (kolonlar DB'de kalir, sadece form UI'sinda gizlenir).
-- ============================================================================

ALTER TABLE invoices ADD COLUMN currency VARCHAR(3) DEFAULT 'TRY';
ALTER TABLE invoices ADD COLUMN notes TEXT;
ALTER TABLE purchase_invoices ADD COLUMN currency VARCHAR(3) DEFAULT 'TRY';
ALTER TABLE purchase_invoices ADD COLUMN notes TEXT;

-- bkz. yorum (2) - discount1/discount2 (yuzde) ile AYNI satirda birlikte
-- kullanilmaz; frontend '%' modundaysa discount1/discount2, 'TL' modundaysa
-- discount_amount doldurur (PricingCalculator.computeLine bunu yuzde
-- indirimlerinden SONRA, KDV'den ONCE dusen ayri bir asama olarak uygular).
ALTER TABLE invoice_items ADD COLUMN discount_amount DECIMAL(18,2) DEFAULT 0;

ALTER TABLE delivery_notes ADD COLUMN actual_ship_date TIMESTAMP;
ALTER TABLE delivery_notes ADD COLUMN vehicle_plate VARCHAR(20);
ALTER TABLE delivery_notes ADD COLUMN carrier_tax_number VARCHAR(11);
ALTER TABLE delivery_note_items ADD COLUMN notes VARCHAR(255);

-- bkz. PROGRESS.md madde 39 (3.A) - "Birim Fiyat (Opsiyonel)": V10'da yanlislikla
-- zorunlu (is_required=true) isaretlenmisti (irsaliye tutar/KDV icermez, salt bilgi
-- amaclidir) - gorevde acikca "Opsiyonel" istendigi icin duzeltildi.
UPDATE field_definitions SET is_required = false
WHERE screen_key = 'sales.delivery_notes.form' AND field_key = 'unit_price';

-- ============================================================================
-- Fatura formundan kaldirilan alanlar (bkz. yorum (4)). is_locked=true ile
-- Kurulum'dan tekrar aktife alinmasi da engellenir (gorevde "kesinlikle
-- kaldirin" seklinde tanimlandigi icin bilincli/kalici bir karar).
-- ============================================================================
UPDATE field_definitions SET is_active = false, is_locked = true
WHERE screen_key = 'sales.invoices.form' AND field_key IN ('tasiyici_firma', 'surucu_adi', 'arac_plakasi', 'contract_number');

UPDATE field_definitions SET is_active = false, is_locked = true
WHERE screen_key = 'purchases.invoices.form' AND field_key = 'contract_number';

-- ============================================================================
-- Yeni alanlarin field_definitions kayitlari.
-- ============================================================================
INSERT INTO field_definitions (company_id, screen_key, screen_label, field_key, field_label, description, field_scope, field_type, dropdown_options, is_active, is_required, group_key)
VALUES
(1, 'sales.invoices.form', 'Satis Faturasi', 'currency', 'Para Birimi',
 'Faturanin duzenlendigi para birimi (varsayilan TRY).', 'HEADER', 'DROPDOWN', 'MASTER:CURRENCY', true, false, 'GENERAL'),
(1, 'sales.invoices.form', 'Satis Faturasi', 'notes', 'Not / Aciklama',
 'e-Faturada gorunecek not (IBAN, siparis notu vb.).', 'HEADER', 'TEXT', NULL, true, false, 'GENERAL'),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'currency', 'Para Birimi',
 'Faturanin duzenlendigi para birimi (varsayilan TRY).', 'HEADER', 'DROPDOWN', 'MASTER:CURRENCY', true, false, NULL),
(1, 'purchases.invoices.form', 'Satin Alma Faturasi', 'notes', 'Not / Aciklama',
 'Faturaya ait serbest not.', 'HEADER', 'TEXT', NULL, true, false, NULL),

(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma', 'actual_ship_date', 'Fiili Sevk Tarihi/Saati',
 'Malin fiilen aracina yuklenip sevk edildigi tarih/saat (e-Irsaliye icin zorunlu).', 'HEADER', 'DATE', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma', 'vehicle_plate', 'Arac Plakasi',
 'Sevkiyati yapan aracin plaka numarasi (e-Irsaliye icin zorunlu).', 'HEADER', 'TEXT', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma', 'carrier_tax_number', 'Tasiyici VKN',
 'Sevkiyati gerceklestiren tasiyici firmanin/kisinin VKN/TCKN numarasi (e-Irsaliye icin zorunlu).', 'HEADER', 'TEXT', NULL, true, true, NULL),
(1, 'sales.delivery_notes.form', 'Irsaliye Olusturma', 'item_notes', 'Aciklama / Not',
 'Kalem satirina ozel serbest aciklama.', 'LINE_ITEM', 'TEXT', NULL, true, false, NULL),

(1, 'purchases.delivery_notes.form', 'Gelen Irsaliye Kaydi', 'actual_ship_date', 'Fiili Sevk Tarihi/Saati',
 'Malin fiilen tedarikciden sevk edildigi tarih/saat.', 'HEADER', 'DATE', NULL, true, true, NULL),
(1, 'purchases.delivery_notes.form', 'Gelen Irsaliye Kaydi', 'vehicle_plate', 'Arac Plakasi',
 'Sevkiyati yapan aracin plaka numarasi.', 'HEADER', 'TEXT', NULL, true, false, NULL),
(1, 'purchases.delivery_notes.form', 'Gelen Irsaliye Kaydi', 'carrier_tax_number', 'Tasiyici VKN',
 'Sevkiyati gerceklestiren tasiyici firmanin/kisinin VKN/TCKN numarasi.', 'HEADER', 'TEXT', NULL, true, false, NULL),
(1, 'purchases.delivery_notes.form', 'Gelen Irsaliye Kaydi', 'item_notes', 'Aciklama / Not',
 'Kalem satirina ozel serbest aciklama.', 'LINE_ITEM', 'TEXT', NULL, true, false, NULL);

-- ============================================================================
-- Yevmiye ters kaydi (reversal) icin yeni posting_rules - onaylanmis bir
-- faturanin iptalinde ORIJINAL kaydin BIREBIR tersi (ayni hesaplar, taraflar
-- ters) islenir (bkz. serp-spec.md ilke #10 "Tersine Kayit Simetrisi").
-- Bilincli olarak SALES_RETURN_APPROVED'daki 610.01 (Satistan Iadeler) hesabi
-- KULLANILMAZ - bu kural fiziksel bir iade degil, faturanin hic
-- var olmamis sayilmasidir (voided), bu yuzden orijinal 600.01/153.01
-- hesaplarinin tam simetrik tersi dogru muhasebe davranisidir.
-- ============================================================================
INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (6, 1, 'SALES_INVOICE_CANCELLED', '{"all":[{"field":"payment_type","operator":"EQUALS","value":"CREDIT"}]}', 10, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (6, '600.01', 'DEBIT', 'NET_TOTAL', 1),
    (6, '391.01', 'DEBIT', 'VAT_TOTAL', 2),
    (6, '120.01', 'CREDIT', 'GRAND_TOTAL', 3);

INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (7, 1, 'SALES_INVOICE_CANCELLED', '{"all":[{"field":"payment_type","operator":"EQUALS","value":"CASH"}]}', 20, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (7, '600.01', 'DEBIT', 'NET_TOTAL', 1),
    (7, '391.01', 'DEBIT', 'VAT_TOTAL', 2),
    (7, '{DEFAULT_CASH_ACCOUNT}', 'CREDIT', 'GRAND_TOTAL', 3);

INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (8, 1, 'PURCHASE_INVOICE_CANCELLED', NULL, 10, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (8, '320.01', 'DEBIT', 'GRAND_TOTAL', 1),
    (8, '153.01', 'CREDIT', 'NET_TOTAL', 2),
    (8, '191.01', 'CREDIT', 'VAT_TOTAL', 3);

SELECT setval('posting_rules_id_seq', 8);

-- ============================================================================
-- Fatura Senaryosu otomasyonu (bkz. PROGRESS.md madde 39 B2): musteri e-Fatura
-- mukellefi degilse fatura profili otomatik EARSIV atanir - bu deger V17'de
-- seed edilen INVOICE_PROFILE master verisinde (TEMEL_FATURA/TICARI_FATURA)
-- yoktu, burada eklenir.
-- ============================================================================
INSERT INTO master_data_items (company_id, category, code, name, extra_text, display_order)
VALUES (1, 'INVOICE_PROFILE', 'EARSIV', 'E-Arsiv Fatura', NULL, 3);
