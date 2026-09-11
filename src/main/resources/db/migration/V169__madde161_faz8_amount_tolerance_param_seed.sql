-- bkz. PROGRESS madde 161 FAZ 8 - EDOC_INBOX_AMOUNT_TOLERANCE_ABS/PCT katalog tanımı
-- (PurchaseParameters.java) V168 sonrasında eklendi ama sistem_parameters seed satırları
-- unutulmuştu (ParameterCatalogConsistencyTest#everyCatalogKeyHasASeededRow bunu yakaladı).
-- bkz. V157__inbound_edocuments.sql EDOC_INBOX_* seed'leriyle AYNI desen.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'EDOC_INBOX_AMOUNT_TOLERANCE_ABS', 'DECIMAL', '10',
       'Gelen e-Fatura tutarı, eşleştiği Satın Alma Siparişi tutarından bu kadar (TL) veya daha az sapıyorsa otomatik taslak engellenmez (yuvarlama/küçük kargo farkı). İki toleranstan (mutlak/yüzde) hangisi daha gevşekse o uygulanır.',
       true, 'Tutar Toleransı (Mutlak)', '', 'TL'
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDOC_INBOX_AMOUNT_TOLERANCE_ABS'
);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'PURCHASE', 'EDOC_INBOX_AMOUNT_TOLERANCE_PCT', 'DECIMAL', '1',
       'Gelen e-Fatura tutarı, eşleştiği Satın Alma Siparişi tutarından bu yüzdeden az sapıyorsa otomatik taslak engellenmez. Tolerans aşılırsa belge MATCHED''de kalır (otomatik taslak oluşmaz), kullanıcı manuel inceleyip içe aktarmalıdır.',
       true, 'Tutar Toleransı (Yüzde)', '', '%'
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDOC_INBOX_AMOUNT_TOLERANCE_PCT'
);
