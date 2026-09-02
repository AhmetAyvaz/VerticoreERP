-- =====================================================================
-- PROGRESS madde 127 FAZ 9 - ikincil arşiv kopyası kök dizini (spec §43).
-- İkincil kopyanın bulunması BİRİNCİL muhafaza sorumluluğunu ORTADAN KALDIRMAZ.
-- =====================================================================
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'EDEFTER', 'EDEFTER_SECONDARY_STORAGE_ROOT', 'STRING', '',
       'e-Defter arşivinin ikincil kopyasının yazılacağı kök dizin (spec §43). Boşsa ikincil kopya oluşturulmaz - birincil arşiv yine de zorunludur.',
       true, 'e-Defter İkincil Arşiv Dizini', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDEFTER_SECONDARY_STORAGE_ROOT'
);
