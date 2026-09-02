-- =====================================================================
-- PROGRESS madde 127 FAZ 3 - e-Defter mükellef tipi (deadline formülü girdisi, spec §65).
-- Parametrik: mevcut system_parameters deseni (her şirket kendi değerini seçer).
-- CORPORATE (Kurumlar Vergisi mükellefi) | INDIVIDUAL (Gelir Vergisi mükellefi)
-- =====================================================================
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'EDEFTER', 'EDEFTER_TAXPAYER_TYPE', 'ENUM', 'CORPORATE',
       'e-Defter berat yükleme son tarihi hesabında kullanılan mükellef tipi (spec §65). Gerçek son tarih formülü edefter_rule_versions/DEADLINE_FORMULA kuralından okunur.',
       true, 'e-Defter Mükellef Tipi', 'CORPORATE,INDIVIDUAL', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'EDEFTER_TAXPAYER_TYPE'
);
