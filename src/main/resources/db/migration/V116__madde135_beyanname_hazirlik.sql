-- bkz. PROGRESS madde 135 / test_audit_results.md [TC-VERGI-142/143] - Ba/Bs + KDV1 + Muhtasar
-- (MUHSGK) beyanname hazırlık ekranları. Salt hesaplama/özet (canlı mizan + fatura); GİB XML
-- sertifikasyonu Faz 2 (dış sistem). Bu migration yalnızca eksik TDHP hesabını ekler.

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, x.code, x.name, x.parent, 'AKTIF', x.lvl, 'DEBIT', true, x.sel
FROM companies c
CROSS JOIN (VALUES
    ('19',     'DIGER DONEN VARLIKLAR', '1',   'SINIF',     false),
    ('190',    'DEVREDEN KDV',          '19',  'ANA_HESAP', false),
    ('190.01', 'DEVREDEN KDV',          '190', 'ALT_HESAP', true)
) AS x(code, name, parent, lvl, sel)
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts o WHERE o.company_id=c.id AND o.account_code=x.code);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'ACCOUNTING', 'TAX_BABS_THRESHOLD', 'DECIMAL', '5000',
       'Ba/Bs formu eşiği (KDV hariç) - bir mükellefe ait aylık toplam alım (Ba) / satım (Bs) bu tutarı aşıyorsa forma dahil edilir (2021''den beri 5.000 TL).',
       true, 'Ba/Bs Bildirim Eşiği', '', 'TL'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='TAX_BABS_THRESHOLD');
