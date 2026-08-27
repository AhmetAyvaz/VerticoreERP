-- bkz. AUDIT_REPORT.md v5 bulgu 1.2 - Kasa/Banka hesap silme artık DeletePolicyService
-- desenini (diğer TÜM modüllerle - Müşteri/Tedarikçi/Ürün/Depo - AYNI) kullanıyor.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES (1, 'FINANCE', 'FIN_ACCOUNT_DELETE_WITH_HISTORY_ACTION', 'ENUM', 'WARN_AND_ALLOW',
        'Tahsilat/ödeme, çek/senet veya iç transfer geçmişi olan bir Kasa/Banka/POS hesabı silinmek istendiğinde: engelle, uyarıp izin ver, ya da doğrudan izin ver. (Bakiyesi sıfır olmayan bir hesap bu parametreden bağımsız olarak HER ZAMAN engellenir.)',
        true, 'Geçmişi Olan Hesap Silinmek İstendiğinde', 'BLOCK,WARN_AND_ALLOW,ALLOW', '');
