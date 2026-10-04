-- bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 8) - Faz S / S1f. Kanal sipariş numarası serileri (Numaratör Yönetimi'nden
-- değiştirilebilir). Her şirkete (şablon şirket dahil; yeni şirketler şablondan klonlar) tohumlanır; sayaç 0'dan başlar.
INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, last_reset_year, is_ean13)
SELECT c.id, t.object_type, t.label, t.prefix, '-', 6, 0, true, EXTRACT(YEAR FROM CURRENT_DATE)::int, false
FROM companies c
CROSS JOIN (VALUES
        ('CHANNEL_ORDER_B2B',         'B2B Portal Sipariş No',  'B2B-{YYYY}'),
        ('CHANNEL_ORDER_B2C',         'B2C Mağaza Sipariş No',  'WEB-{YYYY}'),
        ('CHANNEL_ORDER_MARKETPLACE', 'Pazaryeri Sipariş No',   'PZR-{YYYY}')
    ) AS t(object_type, label, prefix)
WHERE NOT EXISTS (
    SELECT 1 FROM numerators n WHERE n.company_id = c.id AND n.object_type = t.object_type
);
