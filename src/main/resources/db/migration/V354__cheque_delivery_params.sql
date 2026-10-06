-- bkz. PROGRESS.md Faz T / T6c - onaylanan çek/senetin fiziksel teslim süresi ve süre dolunca davranış (uyarı | iptal); şirket kendi ayarlar.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'STORE_CHEQUE_DELIVERY_DAYS', 'INTEGER', '7',
       'Finans bayinin cek/senet bildirimini onayladiktan sonra fiziksel evrakin kac gun icinde kuruma ulasmasi beklenir? Sure dolunca asagidaki secime gore uyari verilir ya da siparis iptal edilir.',
       true, 'Vitrin: Cek/Senet Teslim Suresi', '', 'gun'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'STORE_CHEQUE_DELIVERY_DAYS');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'STORE_CHEQUE_OVERDUE_ACTION', 'ENUM', 'WARN',
       'Teslim suresi doldugunda WARN = Finansa uyari bildirimi (siparis durur), CANCEL = siparis otomatik iptal edilir ve bayiye bildirilir.',
       true, 'Vitrin: Cek/Senet Teslim Suresi Dolunca', 'WARN,CANCEL', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'STORE_CHEQUE_OVERDUE_ACTION');
