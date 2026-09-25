-- Yasal sabitler Kontrol Paneli parametresi oldu (varsayilanlar mevzuattaki degerlerle ayni).
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', v.k, v.t, v.val, v.d, true, v.title, '', v.unit
FROM companies c
CROSS JOIN (VALUES
    ('LEGAL_EARSIV_CANCEL_DAYS', 'INTEGER', '7',
     'Yasal parametre: e-Arşiv faturanın düzenleme tarihinden itibaren iptal edilebileceği gün sayısı (GİB e-Arşiv İptal/İtiraz Kılavuzu). Mevzuat değişmedikçe dokunmayın.',
     'e-Arşiv Fatura İptal Süresi (Yasal)', 'gün'),
    ('LEGAL_DECLINING_MAX_RATE', 'DECIMAL', '50',
     'Yasal parametre: VUK 315''e göre azalan bakiyeler yönteminde uygulanabilecek en yüksek amortisman oranı.',
     'Azalan Bakiyeler Amortisman Oran Tavanı (Yasal)', '%')
) AS v(k, t, val, d, title, unit)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k);
