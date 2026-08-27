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
 * SENKRON adıma birleşmişti (`YOLDA_ALICI_ONAYI_BEKLENIYOR` ara-beklemesi kaldırılmıştı) - bu
 * birleşme, o zaman "gerçek bir GİB/alıcı sistemi entegrasyonu bu projenin kapsamında
 * olmadığından sonuç ağırlıklı RASTGELE bir simülasyonla ANINDA üretilir" varsayımına
 * dayanıyordu. Kullanıcının gerçek UBL-TR + entegratör HTTP entegrasyonu talimatıyla (V65) bu
 * varsayım GEÇERSİZLEŞTİ: gerçek bir entegratöre "gönderdik" bilgisi ile alıcının GERÇEKTEN o
 * belgeyi kabul/red ettiği bilgisi FARKLI, ASENKRON olaylardır (biri bizim entegratör
 * çağrımızın sonucu, diğeri karşı tarafın - burada hâlâ gerçek bir alıcı-sistemi webhook'u
 * olmadığından - simülasyonudur). Bu yüzden ikisi TEKRAR ayrıldı: {@code
 * DeliveryNoteService#sendToGib} artık SADECE gerçek entegratör gönderimini yapar (başarılıysa
 * GONDERIME_HAZIR'da KALIR - {@code integratorSentAt} doldurulmuş olmasıyla "gönderildi, sonuç
 * bekleniyor" alt-durumu ayırt edilir - başarısızsa HATA_ALINDI'ya düşer); eski rastgele
 * Kabul/Kısmi Kabul/Red simülasyonu KAYBOLMADI, ayrı bir uç noktaya (`POST
 * /api/delivery-notes/{id}/sorgula`, bkz. DeliveryNoteService#simulateBuyerResponse) taşındı -
 * "Sorgula" adı BİLİNÇLİ olarak eski, kullanıcının zaten bildiği terimle korundu.
 *
 * <p>{@code HATA_ALINDI}: kullanıcının "GİB'e Gönder... gerçek UBL-TR XML paketleme motoru...
 * entegratöre POST edilsin" talimatıyla (V65) artık GERÇEK bir üreticisi var - bu notun ilk
 * yazıldığı tarihte ("bugün onu üreten gerçek bir simüle teknik-hata akışı YOKTUR") henüz
 * gerçek bir dış entegrasyon bu projenin kapsamında değildi; entegratör HTTP çağrısı
 * başarısız olduğunda (bkz. DeliveryNoteService#sendToGib) belge buraya düşer, {@code
 * gibErrorMessage} hata metnini taşır, {@code HATA_ALINDI -&gt; TASLAK} (stoğu geri alarak,
 * bkz. {@link DeliveryNoteStateMachine}) veya doğrudan tekrar {@code sendToGib} ile (stok
 * TEKRAR uygulanmadan) yeniden deneme mümkündür.
 */
public enum DeliveryNoteState {
    TASLAK,
    GONDERIME_HAZIR,
    KESINLESTI,
    HATA_ALINDI,
    REDDEDILDI
}
