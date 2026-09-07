-- bkz. test.md HC-01..HC-05 - ikincil/finansal yevmiye kayitlarini ureten servisler hesap
-- kodunu Java'ya GOMUYORDU (private static final "689.05" vb.). Hesap planini ozellestiren
-- musteride bu kayitlar yanlis/eksik hesaba gidiyordu.
--
-- Cozum: kodlar system_parameters'a tasindi; MEVCUT sabitler VARSAYILAN deger olarak seed
-- edilir (davranis degismez). Bu, Finans modulunun zaten kullandigi desen (POS_ACCT_*,
-- FIN_CEK_ALINAN_ACCOUNT, MEAL_TICKET_COMMISSION_* ...). Servisler
-- systemParameterService.getString(companyId, KEY, <ayni varsayilan>) ile okur.

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, m.module, m.param_key, 'STRING', m.default_value, m.descr, true, m.title, '', ''
FROM companies c
CROSS JOIN (VALUES
    -- HC-01 Fire / Zayi / Imha (StockScrapService)
    ('INVENTORY', 'INV_SCRAP_EXPENSE_ACCOUNT', '689.05', 'Fire/zayi/imha gideri hesabi',                 'Fire/Zayi Gider Hesabi'),
    ('INVENTORY', 'INV_SCRAP_STOCK_ACCOUNT',   '153.01', 'Fire fisinde alacaklandirilan ticari mal hesabi','Fire Stok Hesabi'),
    ('INVENTORY', 'INV_SCRAP_VAT_ACCOUNT',     '391.20', 'KDV 30/c indirilen KDV duzeltme hesabi (hesaplanan KDV)', 'Fire KDV Duzeltme Hesabi'),
    -- HC-04 Duran varlik elden cikarma / yeniden degerleme (DepreciationService)
    ('ACCOUNTING', 'ASSET_DISPOSAL_GAIN_ACCOUNT', '679.03', 'Duran varlik satis kari hesabi',            'Sabit Kiymet Satis Kari'),
    ('ACCOUNTING', 'ASSET_DISPOSAL_LOSS_ACCOUNT', '689.03', 'Duran varlik satis zarari hesabi',          'Sabit Kiymet Satis Zarari'),
    ('ACCOUNTING', 'ASSET_REVALUATION_FUND_ACCOUNT', '522.01', 'VUK Muk.298 yeniden degerleme artislari (ozkaynak)', 'Yeniden Degerleme Fonu'),
    ('ACCOUNTING', 'ASSET_DISPOSAL_DEFAULT_COLLECTION_ACCOUNT', '100.01', 'Elden cikarmada tahsil hesabi belirtilmezse kullanilan varsayilan (nakit)', 'Elden Cikarma Varsayilan Tahsilat'),
    -- HC-05 Yemek ceki mutabakati (MealTicketReconciliationService)
    ('FINANCE', 'MEAL_TICKET_RECEIVABLE_ACCOUNT', '108.02', 'Yemek ceki firmasindan alacak (diger hazir degerler) hesabi', 'Yemek Ceki Alacak Hesabi'),
    -- HC-02 Kur degerleme (FxRevaluationService)
    ('ACCOUNTING', 'FX_REVAL_AR_ACCOUNT', '120.01', 'Kur degerlemesinde alicilar (ticari alacak) hesabi','Kur Degerleme - Alicilar'),
    ('ACCOUNTING', 'FX_REVAL_AP_ACCOUNT', '320.01', 'Kur degerlemesinde saticilar (ticari borc) hesabi', 'Kur Degerleme - Saticilar'),
    -- HC-03 Kurus yuvarlama dengeleme (FinanceJournalPostingService)
    ('FINANCE', 'FIN_ROUNDING_GAIN_ACCOUNT', '679.01', 'Kurus yuvarlama fazlaligi icin diger olagandisi gelir hesabi', 'Yuvarlama Geliri Hesabi'),
    ('FINANCE', 'FIN_ROUNDING_LOSS_ACCOUNT', '689.01', 'Kurus yuvarlama eksikligi icin diger olagandisi gider hesabi', 'Yuvarlama Gideri Hesabi')
) AS m(module, param_key, default_value, descr, title)
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = m.param_key
);
