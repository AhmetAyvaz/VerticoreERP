package com.serp.domain.deliverynote;

/**
 * bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY VE İADE
 * EKRANLARI TEMİZLİĞİ" master prompt bölüm 1 - Fatura ve İrsaliye için ORTAK 5 statülük yeni
 * mimari. Eski 7 değerli ("e-İRSALİYE KESİN STATE MACHINE..." master promptunun kurduğu,
 * PROGRESS.md madde 63-68 zincirinde inşa edilen TASLAK/ONAY_BEKLIYOR/GONDERIME_HAZIR/
 * YOLDA_ALICI_ONAYI_BEKLENIYOR/KABUL_EDILDI/KISMI_KABUL/REDDEDILDI) makine BİLİNÇLİ olarak
 * (kullanıcıya AÇIKÇA soruldu, "literal DB-seviyesinde sadeleştir" onayı alındı) buraya
 * SIĞDIRILDI - V45 migration eski verileri şu eşlemeyle taşır:
 *
 * <pre>
 *   TASLAK                          -&gt; TASLAK
 *   ONAY_BEKLIYOR                   -&gt; GONDERIME_HAZIR   ("Onay Bekliyor/Gönderiliyor" grubu)
 *   GONDERIME_HAZIR                 -&gt; GONDERIME_HAZIR
 *   YOLDA_ALICI_ONAYI_BEKLENIYOR    -&gt; GONDERIME_HAZIR   (henüz KESİNLEŞMEMİŞ, "gönderiliyor")
 *   KABUL_EDILDI                    -&gt; KESINLESTI        ("Başarılı/Onaylandı" grubu)
 *   KISMI_KABUL                     -&gt; KESINLESTI        (aynı grup - bkz. aşağıdaki not)
 *   REDDEDILDI                      -&gt; REDDEDILDI
 * </pre>
 *
 * <p><b>Kısmi Kabul'ün akıbeti (bilinçli, dokümante edilmiş kayıp):</b> yeni 5 statüde "kısmi"
 * kavramı için ayrı bir kova YOK - bu üst-düzey STATÜ rozetinde artık Tam Kabul ile Kısmi Kabul
 * görsel olarak AYIRT EDİLEMEZ (ikisi de KESINLESTI). Alt-seviye veri KAYBOLMAZ: {@code
 * DeliveryNoteItem.acceptedQuantity}/{@code rejectedQuantity}/{@code rejectionReason} ve
 * Karantina stok hareketleri (KISMI_KABUL_KARANTINA) HİÇ DEĞİŞMEDEN çalışmaya devam eder -
 * "Hatalı/Eksik Listesi" ekranı artık {@code state==KISMI_KABUL} yerine doğrudan {@code
 * rejectedQuantity>0} kontrolüyle tetiklenir (bkz. DeliveryNoteListPage.tsx).
 *
 * <p><b>İş akışı sadeleşmesi:</b> eski 2 adımlı "Onaya Gönder -&gt; Onayla" TEK adıma
 * ("Gönderime Hazırla", {@code DeliveryNoteService#submitForApproval} artık doğrudan
 * TASLAK-&gt;GONDERIME_HAZIR yapıp stoğu da uygular - eski {@code approveInternal}/`/approve`
 * uç noktası KALDIRILDI); eski 2 adımlı "GİB'e Gönder -&gt; (ayrı, sonradan) Sorgula" TEK,
 * SENKRON adıma birleşti ({@code DeliveryNoteService#sendToGib} artık aynı çağrıda simülasyonu
 * çalıştırıp doğrudan KESINLESTI/REDDEDILDI döner - eski ayrı {@code sorgula()}/`/sorgula` uç
 * noktası KALDIRILDI, `YOLDA_ALICI_ONAYI_BEKLENIYOR` ara-beklemesi hiç YOKTUR artık).
 *
 * <p>{@code HATA_ALINDI}: GÖREV'in istediği 5. değer olarak ENUM'da TANIMLIDIR (durum makinesi
 * {@code HATA_ALINDI -&gt; TASLAK} geçişini de tanımının gereği olarak destekler) ancak bu
 * ERP'nin İrsaliye tarafında bugün onu ÜRETEN gerçek bir simüle teknik-hata akışı YOKTUR (Sorgula
 * simülasyonu yalnızca Kabul/Kısmi Kabul/Red üretir) - yeni bir simülasyon icat etmek bu GÖREV'in
 * kapsamı dışıdır, bilinçli kapsam kararı olarak dokümante edilmiştir.
 */
public enum DeliveryNoteState {
    TASLAK,
    GONDERIME_HAZIR,
    KESINLESTI,
    HATA_ALINDI,
    REDDEDILDI
}
