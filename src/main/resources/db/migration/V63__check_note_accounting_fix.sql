-- bkz. AUDIT_REPORT.md v5 bulgu 1.1/3.1/3.2 - Çek/Senet tam yaşam döngüsü muhasebe düzeltmesi.
-- Eksik alt hesaplar eklenir: 121 (Alacak Senetleri) ve 103 (Verilen Çekler) yalnızca ANA_HESAP
-- olarak vardı, alt hesapları yoktu; 321 (Borç Senetleri) hiç yoktu.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, financial_statement_class, is_selectable)
VALUES
    (1, '121.01', 'ALACAK SENETLERİ - YURTİÇİ', '121', 'AKTIF', 'ALT_HESAP', 'DEBIT', 'DONEN_VARLIK', true),
    (1, '103.01', 'VERİLEN ÇEKLER VE ÖDEME EMİRLERİ', '103', 'AKTIF', 'ALT_HESAP', 'DEBIT', 'DONEN_VARLIK', true),
    (1, '321', 'BORÇ SENETLERİ', '32', 'PASIF', 'ANA_HESAP', 'CREDIT', 'KV_YABANCI_KAYNAK', false),
    (1, '321.01', 'BORÇ SENETLERİ - YURTİÇİ', '321', 'PASIF', 'ALT_HESAP', 'CREDIT', 'KV_YABANCI_KAYNAK', true);

-- bkz. AUDIT_REPORT.md v5 bulgu 3.1 - hesap kodları artık Kontrol Paneli'nden (Finans
-- sekmesi) değiştirilebilir; Java kaynak kodunda sabit kalmaz.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES
    (1, 'FINANCE', 'FIN_CEK_ALINAN_ACCOUNT', 'STRING', '101.01', 'Müşteriden alınan çeklerin işlendiği TDHP hesap kodu.', true, 'Alınan Çek Hesabı', '', ''),
    (1, 'FINANCE', 'FIN_SENET_ALINAN_ACCOUNT', 'STRING', '121.01', 'Müşteriden alınan senetlerin işlendiği TDHP hesap kodu.', true, 'Alınan Senet Hesabı', '', ''),
    (1, 'FINANCE', 'FIN_CEK_VERILEN_ACCOUNT', 'STRING', '103.01', 'Tedarikçiye verilen çeklerin işlendiği TDHP hesap kodu.', true, 'Verilen Çek Hesabı', '', ''),
    (1, 'FINANCE', 'FIN_SENET_VERILEN_ACCOUNT', 'STRING', '321.01', 'Tedarikçiye verilen senetlerin işlendiği TDHP hesap kodu.', true, 'Verilen Senet Hesabı', '', '');
