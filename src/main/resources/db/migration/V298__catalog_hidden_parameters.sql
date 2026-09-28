-- Q6: kod tarafından okunup katalogda bulunmayan (kullanıcının göremediği) 6 parametre kataloğa alındı; tüm şirketlere tohumlanır.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, v.m, v.k, v.t, v.val, v.d, true, v.title, v.opts, v.unit
FROM companies c
CROSS JOIN (VALUES
    ('SALES', 'SALES_OFFER_EXPIRED_CONVERT_POLICY', 'ENUM', 'BLOCK',
     'Geçerlilik tarihi geçmiş satış teklifinin siparişe dönüştürülmesi: BLOCK = engelle (teklifi revize edin), ALLOW = izin ver.',
     'Süresi Geçmiş Teklif Siparişe Dönüşsün mü?', 'BLOCK,ALLOW', ''),
    ('SALES', 'PRICING_PRICE_SCALE', 'INTEGER', '2',
     'Fiyat motorunun hesapladığı birim fiyatların yuvarlanacağı ondalık hane sayısı.',
     'Fiyat Yuvarlama Hane Sayısı', '', ''),
    ('SALES', 'PRICING_ROUND_MODE', 'ENUM', 'HALF_UP',
     'Fiyat motoru birim fiyat yuvarlama yöntemi (Java RoundingMode): HALF_UP = 0,5 ve üstü yukarı.',
     'Fiyat Yuvarlama Yöntemi', 'HALF_UP,HALF_EVEN,HALF_DOWN,UP,DOWN,CEILING,FLOOR', ''),
    ('SALES', 'SALES_INV_JOURNAL_MOMENT', 'ENUM', 'ON_APPROVE',
     'Yevmiye fişinin kesildiği an: ON_APPROVE = fatura onayında (yardımcı defter = büyük defter), ON_CONFIRM = GİB onayında. e-Arşiv/kağıt faturada her koşulda onay anında kesilir.',
     'Satış Faturası Yevmiye Anı', 'ON_APPROVE,ON_CONFIRM', ''),
    ('PURCHASE', 'EDOC_INBOX_FIRST_RUN_DAYS', 'INTEGER', '30',
     'Entegratörden gelen e-belge kutusu ilk kez çekilirken kaç gün geriye gidileceği.',
     'Gelen Kutusu İlk Çekim Geriye Dönüş', '', 'gün'),
    ('PURCHASE', 'EDOC_INBOX_MAX_PER_POLL', 'INTEGER', '60',
     'Her gelen e-belge çekiminde işlenecek en fazla belge sayısı (entegratör sınırlarına takılmamak için).',
     'Çekim Başına En Fazla Belge', '', '')
) AS v(m, k, t, val, d, title, opts, unit)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k);
