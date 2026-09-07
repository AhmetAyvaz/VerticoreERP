-- bkz. test.md HC-14 - bordro fazla-mesai saatlik ücreti = aylık brüt / aylık normal çalışma
-- saati. Eskiden PayrollService'te sabit "225" (haftalık 45 saat × 4,33 ~ 30 gün × 7,5 saat).
-- Sözleşmesel farklı çalışma süresi (örn. haftalık 40 saat) olan işletme için parametrik.
-- PayrollService fallback zaten "225" döndürür; bu satır yalnızca Kontrol Paneli'nde
-- görünür/düzenlenebilir kılar.

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', 'HR_MONTHLY_WORK_HOURS', 'DECIMAL', '225',
       'Aylık normal çalışma saati (fazla mesai saatlik ücreti = aylık brüt / bu değer). Varsayılan 225 = 30 gün × 7,5 saat (haftalık 45 saat). 0 → 225 kullanılır.',
       true, 'Aylık Normal Çalışma Saati', '', 'saat'
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'HR_MONTHLY_WORK_HOURS'
);
