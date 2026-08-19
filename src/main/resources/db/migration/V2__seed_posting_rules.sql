-- =====================================================================
-- SERP Faz 1 - Demo/seed veri: sirket, kasa/banka hesaplari, hesap plani
-- ve serp-spec.md SS9.3'teki posting_rules + posting_rule_lines ornekleri.
-- Bu veri olmadan posting_rules tablosu bos kalir ve fatura/iade onaylari
-- "eslesen aktif posting_rule bulunamadi" hatasi verir.
-- =====================================================================

INSERT INTO companies (id, name, tax_number, default_currency) VALUES
    (1, 'Demo Ticaret A.S.', '1234567890', 'TRY');
SELECT setval('companies_id_seq', 1);

-- Kasa/Banka hesaplari (SS9.3 {DEFAULT_CASH_ACCOUNT} / {DEFAULT_PAYMENT_ACCOUNT} cozumlemesi icin)
INSERT INTO cash_bank_accounts (id, company_id, account_name, account_type, currency, account_code, current_balance) VALUES
    (1, 1, 'Ana Kasa', 'KASA', 'TRY', '100.01', 0),
    (2, 1, 'Tedarikci Odeme Hesabi', 'BANKA', 'TRY', '102.01', 0);
SELECT setval('cash_bank_accounts_id_seq', 2);

INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description) VALUES
    (1, 'SALES_INV_DEFAULT_CASH_ACCOUNT_ID', '1', 'INTEGER', 'SALES', 'Standart pesin fatura kasa/banka hesabi'),
    (1, 'POS_DEFAULT_CASH_ACCOUNT_ID', '1', 'INTEGER', 'SALES', 'POS satislarinda kullanilacak kasa hesabi'),
    (1, 'SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID', '1', 'INTEGER', 'SALES', 'Sicak satista dogrudan fatura kasa hesabi'),
    (1, 'PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID', '2', 'INTEGER', 'PURCHASE', 'Pesin alis faturasinin cikacagi kasa/banka hesabi');

-- Tek Duzen Hesap Plani (kurallarda kullanilan kodlar)
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type) VALUES
    (1, '100.01', 'Kasa', '100', 'AKTIF'),
    (1, '102.01', 'Bankalar', '102', 'AKTIF'),
    (1, '120.01', 'Alicilar', '120', 'AKTIF'),
    (1, '153.01', 'Ticari Mallar', '153', 'AKTIF'),
    (1, '191.01', 'Indirilecek KDV', '191', 'AKTIF'),
    (1, '320.01', 'Saticilar', '320', 'PASIF'),
    (1, '391.01', 'Hesaplanan KDV', '391', 'PASIF'),
    (1, '600.01', 'Yurtici Satislar', '600', 'GELIR'),
    (1, '610.01', 'Satistan Iadeler', '610', 'GELIR');

-- Vadeli Satis Faturasi (SS9.3 "Kural Ornegi (Vadeli Satis Faturasi)")
INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (1, 1, 'SALES_INVOICE_APPROVED', '{"all":[{"field":"payment_type","operator":"EQUALS","value":"CREDIT"}]}', 10, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (1, '120.01', 'DEBIT', 'GRAND_TOTAL', 1),
    (1, '600.01', 'CREDIT', 'NET_TOTAL', 2),
    (1, '391.01', 'CREDIT', 'VAT_TOTAL', 3);

-- Pesin Satis Faturasi (SS9.3 "Kural Ornegi (Pesin Satis Faturasi)")
INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (2, 1, 'SALES_INVOICE_APPROVED', '{"all":[{"field":"payment_type","operator":"EQUALS","value":"CASH"}]}', 20, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (2, '{DEFAULT_CASH_ACCOUNT}', 'DEBIT', 'GRAND_TOTAL', 1),
    (2, '600.01', 'CREDIT', 'NET_TOTAL', 2),
    (2, '391.01', 'CREDIT', 'VAT_TOTAL', 3);

-- Satis Iadesi (SS9.3 "Kural Ornegi (Satis Iadesi)")
INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (3, 1, 'SALES_RETURN_APPROVED', NULL, 10, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (3, '610.01', 'DEBIT', 'NET_TOTAL', 1),
    (3, '391.01', 'DEBIT', 'VAT_TOTAL', 2),
    (3, '120.01', 'CREDIT', 'GRAND_TOTAL', 3);

-- Satin Alma Faturasi (spec'te ayri bir ornek verilmemis; Satin Alma
-- Iadesi kuralinin simetrik tersi olarak turetildi - standart kredili alis).
INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (4, 1, 'PURCHASE_INVOICE_APPROVED', NULL, 10, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (4, '153.01', 'DEBIT', 'NET_TOTAL', 1),
    (4, '191.01', 'DEBIT', 'VAT_TOTAL', 2),
    (4, '320.01', 'CREDIT', 'GRAND_TOTAL', 3);

-- Satin Alma Iadesi (SS9.3 "Kural Ornegi (Satin Alma Iadesi)")
INSERT INTO posting_rules (id, company_id, event_type, condition_json, priority, is_active) VALUES
    (5, 1, 'PURCHASE_RETURN_APPROVED', NULL, 10, true);
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order) VALUES
    (5, '320.01', 'DEBIT', 'GRAND_TOTAL', 1),
    (5, '153.01', 'CREDIT', 'NET_TOTAL', 2),
    (5, '191.01', 'CREDIT', 'VAT_TOTAL', 3);

SELECT setval('posting_rules_id_seq', 5);
