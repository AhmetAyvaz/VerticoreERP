-- =====================================================================
-- Sistem Tanimlamalari (master_data_items) - iki bagimsiz duzeltme:
--
-- 1. Vergi Daireleri: V17'nin her sirkete seed ettigi 8 ornek vergi dairesi (Kadikoy/Besiktas/...)
--    tamamen UYDURMA ORNEK VERIYDI (Birim/Urun Tipi/Musteri-Tedarikci Grubu ile AYNI sorun) - hicbir
--    kod tarafindan KULLANILMIYOR (GIB kodu bos, hicbir posting/e-Fatura mantigi bu isimlere
--    bagli degil). Musteri/tedarikcide FIILEN KULLANILAN (customers.tax_office/suppliers.tax_office
--    esleyen) satirlar KORUNUR, digerleri pasife alinir. Yeni sirketlerde artik hic klonlanmaz
--    (bkz. CompanyProvisioningService#cloneMasterDataItems).
--
-- 2. Fatura Tipi (SATIS/IADE/TEVKIFAT/ISTISNA) ve Odeme Tipi (NAKIT/KREDI_KARTI/HAVALE_EFT/
--    CEK_SENET): BUNLAR ornek veri DEGIL - PaymentController/SalesInvoiceService/PostingBlueprint
--    Registry gibi ~19 dosyada bu TAM kod degeriyle string karsilastirmasi yapiliyor (bkz.
--    docs/muhasebe-hesap-tanimlari-tasarim.md arastirmasi). Jenerik Kurulum ekrani bu satirlarin
--    kodunu/adini serbestce degistirmeye/silmeye izin veriyordu - kullanici yanlislikla "NAKIT"i
--    "Nakit Kasa"ya cevirirse Tahsilat/Odeme postalama mantigi sessizce kirilir. Artik CEKIRDEK
--    (is_system=true): kod DEGISTIRILEMEZ/silinemez (Birim/Urun Tipi ile AYNI ilke), yalnizca
--    Aktif/Pasif ve Ad (gorunum) duzenlenebilir. TUM sirketlerde (yalnizca sablon degil) isaretlenir
--    - kod her sirkette ayni sekilde kullanildigi icin.
-- =====================================================================

ALTER TABLE master_data_items ADD COLUMN is_system BOOLEAN NOT NULL DEFAULT false;

UPDATE master_data_items
SET is_system = true, updated_at = now()
WHERE category = 'INVOICE_TYPE' AND upper(code) IN ('SATIS', 'IADE', 'TEVKIFAT', 'ISTISNA');

UPDATE master_data_items
SET is_system = true, updated_at = now()
WHERE category = 'PAYMENT_TYPE' AND upper(code) IN ('NAKIT', 'KREDI_KARTI', 'HAVALE_EFT', 'CEK_SENET');

-- Vergi Dairesi: kullanimda OLMAYAN seed satirlari pasife al (fiziksel silme yok - tabloda zaten
-- hicbir DELETE ucu yok, bkz. MasterDataController sinif yorumu).
UPDATE master_data_items m
SET is_active = false, updated_at = now()
WHERE m.category = 'TAX_OFFICE'
  AND m.is_active = true
  AND NOT EXISTS (
        SELECT 1 FROM customers c
         WHERE c.company_id = m.company_id AND c.is_deleted = false
           AND lower(btrim(c.tax_office)) = lower(btrim(m.name)))
  AND NOT EXISTS (
        SELECT 1 FROM suppliers s
         WHERE s.company_id = m.company_id AND s.is_deleted = false
           AND lower(btrim(s.tax_office)) = lower(btrim(m.name)));
