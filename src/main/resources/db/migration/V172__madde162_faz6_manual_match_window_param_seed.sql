-- bkz. PROGRESS madde 162 FAZ 6 - EDOC_MANUAL_MATCH_DATE_WINDOW_DAYS katalog tanımı
-- (PurchaseParameters.java) - V169 ile AYNI desen (ParameterCatalogConsistencyTest
-- #everyCatalogKeyHasASeededRow her katalog anahtarının bir seed satırı olmasını şart koşar).
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'EDOC_MANUAL_MATCH_DATE_WINDOW_DAYS', 'INTEGER', '10',
       'Elle girilmiş bir taslak Satın Alma faturasının, gerçek e-Fatura''nın tarihinden en fazla kaç gün önce/sonra girilmiş olabileceği - bu pencere + tutar toleransı içindeki taslaklar ''Mühürleme'' adayı olarak sunulur (asla otomatik/sessiz birleştirilmez).',
       true, 'Taslak Eşleştirme Tarih Penceresi', '', 'Gün'
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDOC_MANUAL_MATCH_DATE_WINDOW_DAYS'
);
