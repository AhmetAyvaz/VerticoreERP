-- Vergi dairesi adlarında Türkçe karakter eksikti (Kadikoy, Cankaya, Besiktas...); cari kartlarındaki metin kopyaları da düzeltilir.
UPDATE master_data_items m SET name = t.tr
FROM (VALUES
    ('Kadikoy Vergi Dairesi', 'Kadıköy Vergi Dairesi'), ('Besiktas Vergi Dairesi', 'Beşiktaş Vergi Dairesi'),
    ('Bogazici Kurumlar Vergi Dairesi', 'Boğaziçi Kurumlar Vergi Dairesi'), ('Cankaya Vergi Dairesi', 'Çankaya Vergi Dairesi'),
    ('Kizilay Vergi Dairesi', 'Kızılay Vergi Dairesi')
) AS t(ascii_name, tr)
WHERE m.category = 'TAX_OFFICE' AND m.name = t.ascii_name;

UPDATE customers c SET tax_office = m.name FROM master_data_items m
WHERE c.tax_office_id = m.id AND m.category = 'TAX_OFFICE' AND c.tax_office IS DISTINCT FROM m.name;
UPDATE suppliers s SET tax_office = m.name FROM master_data_items m
WHERE s.tax_office_id = m.id AND m.category = 'TAX_OFFICE' AND s.tax_office IS DISTINCT FROM m.name;
