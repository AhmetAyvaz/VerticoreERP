-- bkz. PROGRESS madde 115 QA bulgusu (FINDING-26): Dinamik KDV Alt-Hesap Yönlendirmesi.
-- PostingRuleEngine artık fatura/iade kalemlerinin KDV oranına göre yevmiye satırlarını
-- oran-bazlı TDHP alt hesaplarına bölüyor (bkz. VatRateAccountRouter). Bunun için eksik olan
-- alt hesaplar hesap planına eklenir:
--   * 610 (Satıştan İadeler): yalnızca 610.01 vardı ve o da is_deleted=true idi.
--   * %0 (İstisna) matrah alt hesapları (600.00 / 153.00 / 610.00).
-- Zaten mevcut olan .10/.20 alt hesaplarına (600/391/191/153/320/120) dokunulmaz.

-- 610.01: aktif bir posting_rule (SALES_RETURN_APPROVED) tarafından kullanılıyor - geri aktif et.
UPDATE chart_of_accounts SET is_deleted = false
 WHERE account_code = '610.01' AND is_deleted = true;

INSERT INTO chart_of_accounts
    (company_id, account_code, account_name, parent_code, account_type, is_active,
     account_level, normal_balance, financial_statement_class, is_selectable, is_deleted)
SELECT s.company_id, s.account_code, s.account_name, s.parent_code, s.account_type, true,
       'ALT_HESAP', s.normal_balance,
       CASE WHEN s.account_code LIKE '15%' THEN 'DONEN_VARLIK' ELSE NULL END,
       true, false
FROM (VALUES
    (1, '610.00', '%0 (İstisna) Satıştan İadeler',  '610', 'GELIR', 'CREDIT'),
    (1, '610.10', '%10 KDV''Lİ Satıştan İadeler',    '610', 'GELIR', 'CREDIT'),
    (1, '610.20', '%20 KDV''Lİ Satıştan İadeler',    '610', 'GELIR', 'CREDIT'),
    (1, '600.00', '%0 (İstisna) Satışlar',           '600', 'GELIR', 'CREDIT'),
    (1, '153.00', '%0 (İstisna) KDV''Lİ Mallar',     '153', 'AKTIF', 'DEBIT')
) AS s(company_id, account_code, account_name, parent_code, account_type, normal_balance)
WHERE NOT EXISTS (
    SELECT 1 FROM chart_of_accounts c
     WHERE c.company_id = s.company_id AND c.account_code = s.account_code);
