-- =====================================================================
-- PROGRESS madde 126 FAZ 7 - spec §8.1 "Satış Faturası Otomatik Yevmiye Fişi (TDHP)".
--
-- Mevcut otomasyon iskontoyu 600'ün içinde netliyordu. Artık belge onayında
-- PricingAccountingBridge fişe TOPLAMSAL reklasifikasyon uygular:
--   600 YURT İÇİ SATIŞLAR   -> BRÜT satış (matrah + iskonto), KDV oranına göre bölünür
--   611 SATIŞ İSKONTOLARI(-) -> toplam iskonto (Borç), tek konsolide satır
-- Fiş dengede kalır. İskonto yoksa hiçbir şey yapılmaz (sıfır regresyon).
--
-- Bu migration 611 TDHP hesap ailesini (yoktu - yalnızca 610 "Satıştan İadeler"
-- vardı) ve hesap kodunu parametrik kılan ayarı ekler.
-- =====================================================================

-- 611 ANA + KDV oranı alt hesapları (60 grubunun altında, kontra-gelir → DEBIT bakiye).
INSERT INTO chart_of_accounts
    (company_id, account_code, account_name, parent_code, account_type, is_active, account_level, normal_balance, is_selectable, is_deleted)
SELECT c.id, v.code, v.name, v.parent, 'GELIR', TRUE, v.lvl, 'DEBIT', v.selectable, FALSE
FROM companies c
CROSS JOIN (VALUES
    ('611',    'Satis Iskontolari (-)',            '60',  'ANA_HESAP', FALSE),
    ('611.00', '%0 (İstisna) Satış İskontoları',   '611', 'ALT_HESAP', TRUE),
    ('611.01', 'Satis Iskontolari',                '611', 'ALT_HESAP', TRUE),
    ('611.08', '%8 KDV''Lİ Satış İskontoları',     '611', 'ALT_HESAP', TRUE),
    ('611.10', '%10 KDV''Lİ Satış İskontoları',    '611', 'ALT_HESAP', TRUE),
    ('611.18', '%18 KDV''Lİ Satış İskontoları',    '611', 'ALT_HESAP', TRUE),
    ('611.20', '%20 KDV''Lİ Satış İskontoları',    '611', 'ALT_HESAP', TRUE)
) AS v(code, name, parent, lvl, selectable)
WHERE NOT EXISTS (
    SELECT 1 FROM chart_of_accounts x WHERE x.company_id = c.id AND x.account_code = v.code
);

-- Reklasifikasyonun yazacağı konsolide iskonto hesabı (parametrik).
INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic)
SELECT c.id, 'ACCOUNTING_SALES_DISCOUNT_ACCOUNT', '611.01', 'STRING', 'ACCOUNTING',
       'Satış faturası otomatik yevmiye fişinde iskontonun yazılacağı TDHP hesabı (spec §8.1).', true
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p
    WHERE p.company_id = c.id AND p.param_key = 'ACCOUNTING_SALES_DISCOUNT_ACCOUNT'
);
