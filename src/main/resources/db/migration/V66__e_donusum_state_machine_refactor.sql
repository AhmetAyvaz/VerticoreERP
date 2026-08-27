-- bkz. kullanicinin "MASTER PROMPT: E-DONUSUM (E-FATURA & E-IRSALIYE) MIMARISI VE
-- ENTEGRASYON REFACTORING" talimati. V65'te eklenen EINV_INTEGRATOR_* parametreleri bu
-- master prompt'un istedigi isimlerle DEGISTIRILIYOR (yeniden adlandirma - deger korunur);
-- ayrica webhook guvenlik anahtari ve test/canli mod parametreleri eklendi. module='SYSTEM'
-- yapildi (bolum 2 - "Sistem Modulu Altinda ... Entegrasyonlar" sayfasi) - bu sekilde hem
-- yeni dedike sayfada hem (harici gorunurluk icin) genel Kontrol Paneli'nde gorunur.
UPDATE system_parameters SET param_key = 'E_INTEGRATION_BASE_URL', module = 'SYSTEM',
    display_title = 'e-Dönüşüm Entegratör Adresi',
    description = 'e-Fatura/e-İrsaliye entegratör servisinin taban adresi (orn. https://entegrator.ornek.com/api/v1). Boş bırakılırsa hiçbir dış çağrı yapılmaz.'
    WHERE param_key = 'EINV_INTEGRATOR_BASE_URL';
UPDATE system_parameters SET param_key = 'E_INTEGRATION_API_KEY', module = 'SYSTEM',
    display_title = 'e-Dönüşüm API Anahtarı',
    description = 'Entegratör servisine gönderilen isteklerin Authorization: Bearer başlığına eklenecek API anahtarı.'
    WHERE param_key = 'EINV_INTEGRATOR_API_KEY';
UPDATE system_parameters SET param_key = 'E_INTEGRATION_TIMEOUT_MS', module = 'SYSTEM',
    display_title = 'e-Dönüşüm Zaman Aşımı (ms)'
    WHERE param_key = 'EINV_INTEGRATOR_TIMEOUT_MS';

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
VALUES
    (1, 'SYSTEM', 'E_INTEGRATION_WEBHOOK_SECRET', 'STRING', '',
     'Entegratörden gelen webhook (/api/v1/efatura/webhook, /api/v1/eirsaliye/webhook) isteklerinin X-Signature (HMAC-SHA256) veya Authorization: Bearer başlığını doğrulamak için kullanılan paylaşılan gizli anahtar. Boş bırakılırsa TÜM webhook istekleri 401 ile reddedilir (varsayılan güvenli davranış).',
     true, 'e-Dönüşüm Webhook Gizli Anahtarı', '', ''),
    (1, 'SYSTEM', 'E_INTEGRATION_IS_TEST_MODE', 'BOOLEAN', 'true',
     'Açıkken (varsayılan) e-Dönüşüm entegrasyonu test modundadır (UI''de "TEST MODU" rozeti gösterilir); kapatılınca canlı mod olarak işaretlenir - salt bilgilendirici bir rozettir, gönderim mantığını DEĞİŞTİRMEZ (gerçek/test ayrımı entegratörün KENDİ ortam URL''sinin seçimiyle yapılır).',
     true, 'Test Modu', '', '');

-- bkz. bölüm 3 - "GİB_REDDEDİLDİ" artık kalıcı/terminal bir durum (eskiden Invoice/
-- PurchaseInvoice reject akışında status otomatik DRAFT'a dönüyordu, artık dönmüyor - bkz.
-- SalesInvoiceService/PurchaseInvoiceService#rejectEfatura). Var olan veride bu senaryoyu
-- taklit eden kayıt YOKTUR (efatura_status=REJECTED olan faturalar zaten status=DRAFT'tı,
-- yeni akış yalnızca BUNDAN SONRAKİ reddleri etkiler) - geriye dönük veri düzeltmesi gerekmez.

-- bkz. bölüm 3 - e-İrsaliye'ye "KAYDEDILDI" (onay bekliyor, stok henüz uygulanmadı) ara-durumu
-- geri eklendi; DeliveryNoteState.java'nın Java enum'u yeniden adlandırıldı:
--   GONDERIME_HAZIR -> ONAYLANDI (stok uygulanmış, gönderilmeyi bekliyor/gönderiliyor)
--   KESINLESTI      -> GIB_ONAYLANDI (tam kabul) / KISMI_ONAYLANDI (kısmi kabul - yeniden ayrıştırıldı)
--   REDDEDILDI      -> GIB_REDDEDILDI
-- Var olan satırlar bu eşlemeyle taşınır; KISMI_ONAYLANDI ayrımı için o satırdaki kalemlerden
-- en az biri rejected_quantity>0 ise KISMI_ONAYLANDI, aksi halde GIB_ONAYLANDI seçilir (bkz.
-- "Kısmi Kabul'ün akıbeti" notu - V45'te KESINLESTI'ye BİLİNÇLİ olarak birleştirilmişti, bu
-- master prompt'la o karar GEÇERSİZLEŞTİ ve ayrım GERİ getirildi).
UPDATE delivery_notes SET state = 'ONAYLANDI' WHERE state = 'GONDERIME_HAZIR';
UPDATE delivery_notes SET state = 'GIB_REDDEDILDI' WHERE state = 'REDDEDILDI';
UPDATE delivery_notes SET state = 'GIB_ONAYLANDI' WHERE state = 'KESINLESTI'
    AND id NOT IN (SELECT DISTINCT delivery_note_id FROM delivery_note_items WHERE rejected_quantity > 0);
UPDATE delivery_notes SET state = 'KISMI_ONAYLANDI' WHERE state = 'KESINLESTI'
    AND id IN (SELECT DISTINCT delivery_note_id FROM delivery_note_items WHERE rejected_quantity > 0);
