-- bkz. "Döviz Kuru Mekanizması" (PROGRESS madde 233) Bölüm A/B - AccountingParameters.java'ya
-- eklenen 3 yeni katalog anahtarının `system_parameters` seed satırları (ParameterCatalogConsistencyTest
-- #everyCatalogKeyHasASeededRow her katalog anahtarının TÜM şirketler için bir satırı olmasını
-- şart koşar - V172 ile AYNI desen).

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'FX_RATE_POLICY', 'ENUM', 'SAME_DAY',
       'Bugün tarihli bir belge hangi kuru kullansın? SAME_DAY: TCMB o günün kurunu yayınlar '
       || 'yayınlamaz (~15:30) kullanılır. PREVIOUS_DAY_FIXED: gün boyunca TÜM belgeler bir '
       || 'önceki iş gününün (sabit) kurunu kullanır.',
       true, 'Kur Politikası', 'SAME_DAY,PREVIOUS_DAY_FIXED', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'FX_RATE_POLICY'
);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'FX_PAYMENT_GAIN_ACCOUNT', 'STRING', '646.01',
       'Tahsilat/Ödeme sırasında gerçekleşen kur farkı KÂR ise yazılacak TDHP hesabı (kambiyo kârı).',
       true, 'Tahsilat/Ödeme Kur Farkı Kârı Hesabı', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'FX_PAYMENT_GAIN_ACCOUNT'
);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'FX_PAYMENT_LOSS_ACCOUNT', 'STRING', '656.01',
       'Tahsilat/Ödeme sırasında gerçekleşen kur farkı ZARAR ise yazılacak TDHP hesabı (kambiyo zararı).',
       true, 'Tahsilat/Ödeme Kur Farkı Zararı Hesabı', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'FX_PAYMENT_LOSS_ACCOUNT'
);
