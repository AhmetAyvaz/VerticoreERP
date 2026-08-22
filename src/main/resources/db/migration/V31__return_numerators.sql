-- =====================================================================
-- "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.A) -
-- SALES_RETURN/PURCHASE_RETURN Numaratörleri. V23/V24'teki AYNI idempotent
-- (WHERE NOT EXISTS) desen. Diğer numaratörlerin (SALES_INVOICE vb.) aksine
-- bu ikisi ReturnController.create()'te GERÇEKTEN tüketilir (bkz.
-- NumeratorObjectType.java yorumu) - bu yüzden seed satırı olmadan İade
-- Oluşturma ekranı "numaratör tanımlanmamış" hatasıyla tamamen ÇALIŞMAZ
-- durumda kalırdı (mevcut DocumentNumberingService fallback'i BİLİNÇLİ
-- olarak yalnızca savunma amaçlı bırakıldı, normal akışta bu satırlar
-- devreye girer).
-- =====================================================================

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'SALES_RETURN', 'Satis Iade Faturasi', 'IADE-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'SALES_RETURN');

INSERT INTO numerators (company_id, object_type, label, prefix, separator, padding, current_counter, yearly_reset, is_ean13)
SELECT 1, 'PURCHASE_RETURN', 'Satin Alma Iade Faturasi', 'AIADE-{YYYY}', '-', 6, 0, false, false
WHERE NOT EXISTS (SELECT 1 FROM numerators WHERE company_id = 1 AND object_type = 'PURCHASE_RETURN');
