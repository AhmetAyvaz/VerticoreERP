-- Destek girişi: platform ekibinin (süreli, gerekçeli, denetim izli) şirket adına oturum açmasına şirket izin verir/vermez.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SYSTEM', 'SYS_SUPPORT_ACCESS_ENABLED', 'BOOLEAN', 'true',
       'Açıksa platform destek ekibi, gerekçe göstererek ve en fazla 60 dakikalığına şirket adına oturum açabilir; her işlem denetim izine yazılır.',
       true, 'Destek Erişimine İzin Ver', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SYS_SUPPORT_ACCESS_ENABLED');
