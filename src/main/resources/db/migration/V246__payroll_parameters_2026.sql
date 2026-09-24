-- 2026 bordro parametreleri (kaynak: GİB 2026 Gelir Vergisi Tarifesi, 2026 asgari ücret/SGK tavanı ve kıdem tavanı
-- tebliğ özetleri). Ücret gelirleri için 3. dilim 1.500.000 TL. Resolver "en yeni valid_from kazanır" kuralıyla çalışır.
INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, valid_to, note, created_at)
SELECT c.id, v.k, 'COMPANY', NULL, v.val, v.d::date, NULL, v.note, now()
FROM companies c CROSS JOIN (VALUES
    ('HR_MIN_WAGE_GROSS',      '2026-01-01', '33030.00',  '2026 asgari ücret brüt'),
    ('HR_SGK_CEILING',         '2026-01-01', '297270.00', '2026 SGK tavanı'),
    ('HR_INCOME_TAX_BRACKETS', '2026-01-01', '190000:15,400000:20,1500000:27,5300000:35,999999999:40', '2026 GV dilimleri (ücret, yıllık kümülatif)'),
    ('HR_SEVERANCE_CEILING',   '2026-01-01', '64948.77',  'Kıdem tazminatı tavanı 2026/H1'),
    ('HR_SEVERANCE_CEILING',   '2026-07-01', '73729.87',  'Kıdem tazminatı tavanı 2026/H2')
) AS v(k, d, val, note)
WHERE NOT EXISTS (
    SELECT 1 FROM parameter_value p
    WHERE p.company_id = c.id AND p.param_key = v.k AND p.scope_type = 'COMPANY'
      AND p.scope_id IS NULL AND p.valid_from = v.d::date
);
