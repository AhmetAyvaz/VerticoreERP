-- Görev ayrılığı (maker-checker): fatura oluşturan kişinin kendi faturasını onaylaması isteğe bağlı engellenir (varsayılan kapalı).
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, v.m, v.k, 'BOOLEAN', 'false', v.d, true, v.title, '', ''
FROM companies c
CROSS JOIN (VALUES
    ('SALES', 'SALES_INV_APPROVER_MUST_DIFFER', 'Açıksa satış faturasını oluşturan kullanıcı aynı faturayı onaylayamaz (görev ayrılığı).', 'Faturayı Giren Kişi Onaylayamasın'),
    ('PURCHASE', 'PURCH_INV_APPROVER_MUST_DIFFER', 'Açıksa alış faturasını oluşturan kullanıcı aynı faturayı onaylayamaz (görev ayrılığı).', 'Faturayı Giren Kişi Onaylayamasın')
) AS v(m, k, d, title)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k);
