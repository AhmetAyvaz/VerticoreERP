-- bkz. PROGRESS.md Faz T / T7 - vitrin parametreleri: açık hesap limit aşımında davranış (BLOCK | REVIEW) ve "az kaldı" stok eşiği.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'STORE_ON_ACCOUNT_LIMIT_ACTION', 'ENUM', 'BLOCK',
       'Bayi vitrinde acik hesap (vadeli) siparis verirken risk limitini asarsa BLOCK = siparis reddedilir, REVIEW = siparis alinir ama onayiniza (Satis Siparisleri > Odeme Bekleyenler) duser. Risk hesabi Satis risk parametrelerini kullanir.',
       true, 'Vitrin: Acik Hesap Limit Asiminda', 'BLOCK,REVIEW', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'STORE_ON_ACCOUNT_LIMIT_ACTION');

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'STORE_LOW_STOCK_THRESHOLD', 'INTEGER', '5',
       'Vitrinde stok bu miktarin altina inince urun Az kaldi olarak gosterilir (vitrin stok gosterimi Var/Yok/Az kaldi seciliyse).',
       true, 'Vitrin: Az Kaldi Stok Esigi', '', 'adet'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'STORE_LOW_STOCK_THRESHOLD');
