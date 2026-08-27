-- bkz. AUDIT_REPORT.md bulgu 1.5 - "Stok Sayım Fark Fişleri Hiçbir Yevmiye Kaydı Üretmiyor".
-- StockCountingService#approve artık PostingRuleEngine üzerinden postalıyor. PostingContext'in
-- netTotal alanı sayım FAZLASI'nın (679'a - Diğer Olağandışı Gelir), vatTotal alanı sayım
-- EKSİĞİ'nin (689'dan - Diğer Olağandışı Gider) toplam değerini taşır (bkz.
-- StockCountingService#approve yorumu, PayrollService ile AYNI genel-alan-yeniden-kullanım
-- deseni). Her iki tutar da 0 olabilir (yalnızca fazla VEYA yalnızca eksik varsa) - o taraftaki
-- satır çifti 0 tutarlı olarak görünür, fişi dengesiz bırakmaz.
--
-- 153 (Ticari Mallar) VE 679/689 mevcut alt hesapları (153.01/.10/.20 KDV oranına göre;
-- 679.01/689.01 zaten "Kuruş Yuvarlama Farkları" için ayrılmış) sayım farkı için UYGUN
-- DEĞİLDİ - bu yüzden 3 YENİ, amaca özel alt hesap eklenir.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_selectable)
VALUES
    (1, '153.90', 'STOK SAYIM FARKI', '153', 'AKTIF', 'ALT_HESAP', 'DEBIT', 'DONEN_VARLIK', true),
    (1, '679.02', 'STOK SAYIM FAZLASI GELİRİ', '679', 'GELIR', 'ALT_HESAP', 'CREDIT', NULL, true),
    (1, '689.02', 'STOK SAYIM EKSİĞİ GİDERİ', '689', 'GIDER', 'ALT_HESAP', 'DEBIT', NULL, true);

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'STOCK_COUNT_ADJUSTED', NULL, 10, true, 'Stok Sayım Fark Fişi');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '153.90', 'DEBIT', 'NET_TOTAL', 1 FROM posting_rules WHERE company_id = 1 AND event_type = 'STOCK_COUNT_ADJUSTED'
UNION ALL
SELECT id, '679.02', 'CREDIT', 'NET_TOTAL', 2 FROM posting_rules WHERE company_id = 1 AND event_type = 'STOCK_COUNT_ADJUSTED'
UNION ALL
SELECT id, '689.02', 'DEBIT', 'VAT_TOTAL', 3 FROM posting_rules WHERE company_id = 1 AND event_type = 'STOCK_COUNT_ADJUSTED'
UNION ALL
SELECT id, '153.90', 'CREDIT', 'VAT_TOTAL', 4 FROM posting_rules WHERE company_id = 1 AND event_type = 'STOCK_COUNT_ADJUSTED';
