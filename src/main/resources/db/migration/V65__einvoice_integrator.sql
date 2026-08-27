-- bkz. kullanicinin "Sistemdeki e-Fatura ve e-Irsaliye gonderim mantigini degistiriyoruz"
-- talimati - "GIB'e Gonder" butonu artik bir sayfa yonlendirmesi/simulasyon degil, GERCEK bir
-- UBL-TR 2.1 XML paketleyip yapilandirilabilir bir entegrator adresine POST eden bir HTTP
-- cagrisi tetikler (bkz. UblXmlBuilder / EInvoiceIntegratorClient). Adres/kimlik bilgisi
-- application.yml'e degil system_parameters'e eklendi - bu projenin butun "dis/degisken
-- konfigurasyon" ilkesiyle AYNI (bkz. FIN_*/SALES_*/POS_* parametreleri, her sirket kendi
-- entegrator aboneligini secebilmeli), infra-seviyesi (DB baglantisi gibi) bir ayar degil.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES
    (1, 'EFATURA', 'EINV_INTEGRATOR_BASE_URL', 'STRING', '',
     'e-Fatura/e-Irsaliye entegrator servisinin taban adresi (orn. https://entegrator.ornek.com/api/v1). Bos birakilirsa "GIB''e Gonder" aksiyonu entegrator yapilandirilmadigi icin HATA_ALINDI/gonderim hatasi doner - gercek bir adres girilmeden gonderim YAPILMAZ (sessiz simulasyona GERI DUSULMEZ).',
     true, 'e-Fatura Entegrator Adresi', '', ''),
    (1, 'EFATURA', 'EINV_INTEGRATOR_API_KEY', 'STRING', '',
     'Entegrator servisine gonderilen isteklerin Authorization: Bearer basligina eklenecek API anahtari.',
     true, 'e-Fatura Entegrator API Anahtari', '', ''),
    (1, 'EFATURA', 'EINV_INTEGRATOR_TIMEOUT_MS', 'INTEGER', '15000',
     'Entegrator HTTP cagrisi icin baglanti/yanit zaman asimi (milisaniye).',
     true, 'e-Fatura Entegrator Zaman Asimi (ms)', '', 'ms');

-- Invoice/PurchaseInvoice: gercek gonderim denemesinin sonucunu izlenebilir kilan alanlar.
-- `efatura_provider`/`efatura_uuid` invoices'da onceden VARDI ama hicbir akis tarafindan
-- yazilmiyordu (efatura_provider hala DTO'ya bagli degildi) - artik gercek gonderimde doldurulur.
ALTER TABLE invoices ADD COLUMN efatura_send_error TEXT;
ALTER TABLE invoices ADD COLUMN efatura_sent_at TIMESTAMP;

-- purchase_invoices'da satis tarafindaki efatura_provider/efatura_uuid karsiligi hic yoktu
-- (asimetri) - UBL gonderiminin ihtiyac duydugu UUID/saglayici izi icin simetrik hale getirildi.
ALTER TABLE purchase_invoices ADD COLUMN efatura_provider VARCHAR(30);
ALTER TABLE purchase_invoices ADD COLUMN efatura_uuid VARCHAR(100);
ALTER TABLE purchase_invoices ADD COLUMN efatura_send_error TEXT;
ALTER TABLE purchase_invoices ADD COLUMN efatura_sent_at TIMESTAMP;

-- delivery_notes: V36'da state-machine sadelesmesiyle DUSURULEN gib_error_message GERI
-- eklendi - HATA_ALINDI durumu artik ilk kez gercek bir uretici (basarisiz entegrator cagrisi)
-- kazaniyor (bkz. DeliveryNoteState.java javadoc'u "bugun onu ureten gercek bir simule
-- teknik-hata akisi YOKTUR" notu - bu migration'la bu not artik GECERSIZ).
ALTER TABLE delivery_notes ADD COLUMN gib_error_message TEXT;
ALTER TABLE delivery_notes ADD COLUMN integrator_sent_at TIMESTAMP;
