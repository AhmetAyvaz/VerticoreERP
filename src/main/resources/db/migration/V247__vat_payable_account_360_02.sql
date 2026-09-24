-- Ay sonu KDV mahsubunda ödenecek KDV'nin izlendiği alt hesap (360 Ödenecek Vergi ve Fonlar).
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active)
SELECT c.id, '360.02', 'ÖDENECEK KDV', '360', 'PASIF', 'ALT_HESAP', 'CREDIT', true
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.id AND a.account_code = '360.02');
