-- bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
-- EKRANLARI TEMİZLİĞİ" master prompt bölüm 1 - kullanıcıya AÇIKÇA soruldu, "literal DB
-- seviyesinde sadeleştir" onayı alındı (bkz. DeliveryNoteState.java javadoc'u, PROGRESS.md).
-- Eski 7 değerli e-İrsaliye state machine'i ORTAK 5 statüye taşınır:
--   TASLAK                          -> TASLAK                (değişmedi)
--   ONAY_BEKLIYOR                   -> GONDERIME_HAZIR        ("Onay Bekliyor/Gönderiliyor" grubu)
--   GONDERIME_HAZIR                 -> GONDERIME_HAZIR        (değişmedi)
--   YOLDA_ALICI_ONAYI_BEKLENIYOR    -> GONDERIME_HAZIR        (henüz KESİNLEŞMEMİŞ)
--   KABUL_EDILDI                    -> KESINLESTI             ("Başarılı/Onaylandı" grubu)
--   KISMI_KABUL                     -> KESINLESTI             (bilinçli, dokümante edilmiş kayıp -
--                                                               kalem-bazlı accepted/rejected veri
--                                                               ve Karantina stok hareketleri
--                                                               DEĞİŞMEDEN korunur, yalnızca üst
--                                                               düzey statü rozeti sadeleşir)
--   REDDEDILDI                      -> REDDEDILDI             (değişmedi)
UPDATE delivery_notes SET state = CASE state
    WHEN 'ONAY_BEKLIYOR' THEN 'GONDERIME_HAZIR'
    WHEN 'YOLDA_ALICI_ONAYI_BEKLENIYOR' THEN 'GONDERIME_HAZIR'
    WHEN 'KABUL_EDILDI' THEN 'KESINLESTI'
    WHEN 'KISMI_KABUL' THEN 'KESINLESTI'
    ELSE state
END
WHERE state IN ('ONAY_BEKLIYOR', 'YOLDA_ALICI_ONAYI_BEKLENIYOR', 'KABUL_EDILDI', 'KISMI_KABUL');
