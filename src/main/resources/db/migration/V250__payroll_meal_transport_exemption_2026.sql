-- 2026 günlük yemek ve yol yardımı gelir vergisi istisnası: yemek 300 TL (nakit; yemek kartında 330 TL KDV dahil),
-- yol 158 TL (ayni). Temkinli davranıp nakit yemek tutarı alınır; kart kullanan şirket parametreyi 330 yapabilir.
INSERT INTO parameter_value (company_id, param_key, scope_type, scope_id, param_value, valid_from, valid_to, note, created_at)
SELECT c.id, v.k, 'COMPANY', NULL, v.val, DATE '2026-01-01', NULL, v.note, now()
FROM companies c CROSS JOIN (VALUES
    ('HR_MEAL_EXEMPT_DAILY',      '300', '2026 günlük yemek istisnası (nakit; kartta 330)'),
    ('HR_TRANSPORT_EXEMPT_DAILY', '158', '2026 günlük yol yardımı istisnası (ayni)')
) AS v(k, val, note)
WHERE NOT EXISTS (
    SELECT 1 FROM parameter_value p
    WHERE p.company_id = c.id AND p.param_key = v.k AND p.scope_type = 'COMPANY'
      AND p.scope_id IS NULL AND p.valid_from = DATE '2026-01-01'
);
