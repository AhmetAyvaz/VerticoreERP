-- bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
-- EKRANLARI REFACTORING" master prompt bölüm 4 - Maliyet Muhasebesi (STMM) Ters Kaydı:
-- Satış İadesinde ciro ters çevrilirken satılan malın maliyeti de stoğa geri çekilmelidir
-- (153 BORÇ / 621 ALACAK, kalem miktarı × BİRİM STOK MALİYETİ - satış fiyatı DEĞİL).

-- bkz. bölüm 2 "Envanter Giriş Maliyeti Kuralları" - `source_invoice_id` varsa orijinal satış
-- faturasındaki maliyet bedeli kullanılmalıdır; bu yüzden `invoice_items`e satış ANINDAKİ ürün
-- maliyetinin (unitPrice/vatRate ile AYNI "satır snapshot" ilkesi) bir kopyası eklenir. Bu
-- migration'dan ÖNCEKİ satırlarda NULL kalır - `ReturnService` bu durumda ürünün GÜNCEL
-- `products.purchase_price`sine (bu ERP'de henüz gerçek hareketli ağırlıklı ortalama maliyet
-- takibi olmadığından "Stok Ağırlıklı Ortalama Maliyeti"nin en yakın gerçek karşılığı - bilinçli
-- kapsam kararı, bkz. PROGRESS.md) geri düşer.
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS unit_cost NUMERIC(18,2);

-- 621 Satılan Ticari Mallar Maliyeti (GİDER) - satış iadesi STMM ters kaydının ALACAK ayağı.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type)
SELECT 1, '621.01', 'Satilan Ticari Mallar Maliyeti', '621', 'GIDER'
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '621.01');

-- bkz. bölüm 4 - "Satış İade Faturası Yevmiye Kaydı ... STMM Entegrasyonu": mevcut posting_rule
-- id=3 (SALES_RETURN_APPROVED, V2__seed_posting_rules.sql) zaten 610/391/120 satırlarını
-- taşıyordu (dengeli, DEBIT=CREDIT); bu İKİ yeni satır KENDİ İÇİNDE ayrıca dengeli olduğundan
-- (153 BORÇ COST_TOTAL = 621 ALACAK COST_TOTAL) eklenmesi PostingRuleEngine#assertBalanced'i
-- BOZMAZ - toplam kural yine dengeli kalır.
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT 3, '153.01', 'DEBIT', 'COST_TOTAL', 4
WHERE EXISTS (SELECT 1 FROM posting_rules WHERE id = 3 AND event_type = 'SALES_RETURN_APPROVED')
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines WHERE posting_rule_id = 3 AND amount_basis = 'COST_TOTAL' AND side = 'DEBIT');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT 3, '621.01', 'CREDIT', 'COST_TOTAL', 5
WHERE EXISTS (SELECT 1 FROM posting_rules WHERE id = 3 AND event_type = 'SALES_RETURN_APPROVED')
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines WHERE posting_rule_id = 3 AND amount_basis = 'COST_TOTAL' AND side = 'CREDIT');
