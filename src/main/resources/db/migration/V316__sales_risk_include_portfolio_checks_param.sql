-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 10) - Faz S / S1g. Cari risk kontrolüne, müşteriden alınan ve henüz
-- tahsil edilmemiş (portföyde/tahsilde/teminatta) çek/senetlerin dahil edilip edilmeyeceği. Varsayılan false (mevcut davranış).
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'SALES_RISK_INCLUDE_PORTFOLIO_CHECKS', 'BOOLEAN', 'false',
       'Musteriden alinan ve henuz tahsil edilmemis cek/senetler (portfoyde, tahsilde, teminatta) cari risk projeksiyonuna eklensin mi? Dovizli evrakta defter kuruyla TL karsiligi alinir.',
       true, 'Risk Kontrolune Portfoydeki Cek/Senetleri Dahil Et', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SALES_RISK_INCLUDE_PORTFOLIO_CHECKS'
);
