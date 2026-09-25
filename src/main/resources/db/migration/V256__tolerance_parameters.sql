-- DENETIM F1/parametre yapisi: sabit toleranslar ve sureler Kontrol Paneli parametresi oldu (varsayilanlar eski sabitlerle ayni).
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, v.m, v.k, v.t, v.val, v.d, true, v.title, '', v.unit
FROM companies c
CROSS JOIN (VALUES
    ('ACCOUNTING', 'ACCT_ROUNDING_TOLERANCE', 'DECIMAL', '1.00',
     'Fişte borç-alacak farkı bu tutara kadarsa fark yuvarlama hesabına yazılır; üstündeyse fiş reddedilir.', 'Yevmiye Yuvarlama Toleransı', 'TL'),
    ('ACCOUNTING', 'ACCT_SUBLEDGER_TOLERANCE', 'DECIMAL', '1.00',
     'Alt defter (cari, kasa, banka, stok) ile mizan farkı bu tutarı aşarsa mutabakat raporunda FARKLI görünür.', 'Alt Defter Mutabakat Toleransı', 'TL'),
    ('SYSTEM', 'SEC_INVITE_EXPIRY_DAYS', 'INTEGER', '7',
     'Kullanıcıya gönderilen davet bağlantısının geçerlilik süresi.', 'Kullanıcı Daveti Geçerlilik Süresi', 'gün')
) AS v(m, k, t, val, d, title, unit)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SYSTEM', 'SYS_DEFAULT_VAT_RATE', 'DECIMAL', '20',
       'Ürün kartında KDV oranı tanımlı değilse irsaliyeden fatura ve gelen e-belge içe aktarmada kullanılan oran.',
       true, 'Varsayılan KDV Oranı', '', '%'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SYS_DEFAULT_VAT_RATE');
