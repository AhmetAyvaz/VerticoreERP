-- =====================================================================
-- MUSTERI FORMU MANTIKSAL HATA DUZELTMELERI VE READ-ONLY STATUS ENTEGRASYONU
-- bkz. PROGRESS.md madde 32.
--
-- A. is_efaktura_user (e-Fatura Mukellefi mi?) alani elle doldurulan bir
--    DROPDOWN (true/false secimi) DEGIL, VKN/TCKN uzerinden bir sorgu
--    servisiyle SUNUCU TARAFINDA hesaplanan salt-okunur bir durum
--    bilgisidir (bkz. EfaturaMukellefiyetLookupService - Faz 1 yer tutucu,
--    gercek GIB entegrasyonu Faz 2). field_type bunu yansitacak sekilde
--    yeni FieldType.READ_ONLY_STATUS degerine cekiliyor; dropdown_options
--    artik anlamsiz oldugu icin temizleniyor.
-- =====================================================================
UPDATE field_definitions
SET field_type = 'READ_ONLY_STATUS', dropdown_options = NULL
WHERE field_key = 'is_efaktura_user'
  AND screen_key IN ('sales.customers.form', 'purchases.suppliers.form');

-- =====================================================================
-- B. Alan Ayarlari temizligi (idempotent): "company_name" (Ticaret Unvani)
--    disinda, ayni ekranda ayni etikete ("field_label") sahip mukerrer bir
--    kayit varsa pasife/silinmis olarak isaretlenir. Denetlenen gelistirme
--    ortaminda BU SORGUYU CALISTIRMADAN ONCE mukerrer bir "Ticari Unvan"
--    kaydina RASTLANMADI (yalnizca tek bir company_name satiri var, hem
--    Musteri hem Tedarikci ekraninda) - bu blok ileride farkli bir ortamda
--    (orn. manuel/elle eklenmis eski bir satir) benzer bir mukerrerlik
--    olusursa GUVENLE temizleyecek sekilde genel ve idempotent yazildi.
-- =====================================================================
WITH duplicates AS (
    SELECT fd.id
    FROM field_definitions fd
    JOIN field_definitions canon
      ON canon.company_id = fd.company_id
     AND canon.screen_key = fd.screen_key
     AND canon.field_key = 'company_name'
     AND canon.is_deleted = false
    WHERE fd.field_key <> 'company_name'
      AND fd.is_deleted = false
      AND lower(fd.field_label) = lower(canon.field_label)
)
UPDATE field_definitions
SET is_deleted = true, updated_at = now()
WHERE id IN (SELECT id FROM duplicates);
