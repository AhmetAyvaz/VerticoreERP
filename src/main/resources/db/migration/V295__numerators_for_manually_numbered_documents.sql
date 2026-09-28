-- Q4: elle/sayaç dışı numaralanan belgeler Numaratör Yönetimi'ne bağlandı. Mevcut sayaçlardan/kayıt sayısından
-- devam edilir (yeni numara eskilerle çakışmaz). Fire/Serbest meslek makbuzu artık Tahsilat/Ödeme (PAYMENT)
-- numaratörünün sayacını tüketmez.
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, last_reset_year, is_ean13)
SELECT c.id, t.object_type, t.label, t.prefix, '-', 6,
       CASE t.object_type
           WHEN 'EMPLOYEE' THEN COALESCE((SELECT ds.current_value FROM document_sequences ds WHERE ds.company_id = c.id AND ds.sequence_key = 'HR_EMPLOYEE_NO'), 0)
           WHEN 'POS_RECEIPT' THEN COALESCE((SELECT ds.current_value FROM document_sequences ds WHERE ds.company_id = c.id AND ds.sequence_key = 'POS_RECEIPT'), 0)
           WHEN 'STOCK_COUNTING' THEN COALESCE((SELECT ds.current_value FROM document_sequences ds WHERE ds.company_id = c.id AND ds.sequence_key = 'STOCK_COUNTING'), 0)
           WHEN 'STOCK_TRANSFER' THEN (SELECT COUNT(*) FROM stock_transfers x WHERE x.company_id = c.id)
           WHEN 'INTERNAL_TRANSFER' THEN (SELECT COUNT(*) FROM internal_transfers x WHERE x.company_id = c.id)
           WHEN 'COMMERCIAL_AGREEMENT' THEN (SELECT COUNT(*) FROM commercial_agreements x WHERE x.company_id = c.id)
           ELSE 0
       END,
       t.yearly, EXTRACT(YEAR FROM CURRENT_DATE)::int, false
FROM companies c
CROSS JOIN (VALUES
        ('PROFESSIONAL_RECEIPT', 'Serbest Meslek / Müstahsil Makbuzu', 'MAK-{YYYY}', true),
        ('STOCK_COUNTING',       'Stok Sayımı',                        'SYM-{YYYY}', true),
        ('POS_RECEIPT',          'POS Satış Fişi',                     'FIS-{YYYY}', true),
        ('EMPLOYEE',             'Personel Sicil No',                  'PER',        false),
        ('STOCK_SCRAP',          'Fire Belgesi',                       'FRE-{YYYY}', true),
        ('STOCK_TRANSFER',       'Depo Transferi',                     'TRF-{YYYY}', true),
        ('INTERNAL_TRANSFER',    'Kasa/Banka Virman',                  'VRM-{YYYY}', true),
        ('COMMERCIAL_AGREEMENT', 'Ticari Anlaşma',                     'AGR-{YYYY}', true),
        ('FIXED_ASSET',          'Sabit Kıymet Kodu',                  'DMR-{YYYY}', true)
    ) AS t(object_type, label, prefix, yearly)
WHERE NOT EXISTS (
    SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = t.object_type
);
