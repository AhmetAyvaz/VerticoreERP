package com.serp.domain.deliverynote;

/**
 * bkz. kullanıcının "MASTER PROMPT: E-DÖNÜŞÜM (E-FATURA &amp; E-İRSALİYE) MİMARİSİ VE
 * ENTEGRASYON REFACTORING" bölüm 3 - İrsaliye Statü &amp; Buton Haritası, BİREBİR uygulanan
 * 7 değerli state machine. Bu, önceki iki master promptun ("FATURA &amp; İRSALİYE STATÜ
 * SADELEŞTİRMESİ..." ve "GİB'e Gönder gerçek entegrasyon", V65) verdiği kararların BİLİNÇLİ
 * olarak KISMEN GERİ ALINMASIDIR - yeni master prompt daha AYRINTILI bir durum ayrımı istiyor:
 *
 * <pre>
 *   TASLAK          -&gt; TASLAK           (değişmedi)
 *   (yeni)          -&gt; KAYDEDILDI       (YENİ - "Kaydet", onay bekliyor, stok HENÜZ YOK)
 *   GONDERIME_HAZIR -&gt; ONAYLANDI        (yeniden adlandırıldı - "Onayla", stok UYGULANDI)
 *   HATA_ALINDI     -&gt; HATA_ALINDI      (V65'te eklendi, DEĞİŞMEDİ - gerçek entegratör HTTP
 *                                         gönderim hatası; bu master promptun 7 durumluk
 *                                         listesinde AYRICA yer almaz ama teknik bir gönderim
 *                                         hatası business-state'ten FARKLI bir kavram olduğundan
 *                                         BİLİNÇLİ olarak KORUNDU, bkz. sınıf yorumunun devamı)
 *   KESINLESTI      -&gt; GIB_ONAYLANDI    (yeniden adlandırıldı, yalnızca TAM kabul)
 *   (yeni)          -&gt; KISMI_ONAYLANDI  (YENİDEN AYRIŞTIRILDI - V45'te "bilinçli, dokümante
 *                                         edilmiş kayıp" olarak GIB_ONAYLANDI'ya birleştirilmişti,
 *                                         bu master promptla o karar GEÇERSİZLEŞTİ)
 *   REDDEDILDI      -&gt; GIB_REDDEDILDI   (yeniden adlandırıldı)
 * </pre>
 *
 * <p><b>HATA_ALINDI'nın bu master promptun tablosunda görünmemesi:</b> master prompt, GİB/
 * entegratör ile olan İŞ (business) durum makinesini tarif ediyor - "entegratöre ulaşamadık"
 * gibi bir TRANSPORT/teknik hata bu iş akışının parçası değildir (V65'te build edilip test
 * edilmiş, gerçek bir ihtiyaca karşılık gelen bir durum). Bilinçli kapsam kararı: HATA_ALINDI
 * KORUNDU, {@code ONAYLANDI} durumunun bir "alt-durumu" (retry edilebilir, stok TEKRAR
 * uygulanmadan) olarak davranmaya devam eder.
 *
 * <p><b>KISMI_ONAYLANDI'nın geri gelmesi:</b> {@code DeliveryNoteItem.acceptedQuantity}/{@code
 * rejectedQuantity} zaten satır bazlı gerçeği taşıyordu (V45'te bu veri hiç KAYBOLMADI, yalnızca
 * ÜST-DÜZEY statü rozeti Tam Kabul ile ayırt edilemiyordu) - şimdi {@link
 * DeliveryNoteService#simulateBuyerResponse} tam kabulde {@code GIB_ONAYLANDI}, kısmi kabulde
 * {@code KISMI_ONAYLANDI} yazar (aynı %70/%15/%15 dağılımı, DAVRANIŞ DEĞİŞMEDEN).
 *
 * <p><b>Genişletilmiş akış:</b> TASLAK -[Kaydet]-&gt; KAYDEDILDI -[Onayla]-&gt; ONAYLANDI (stok
 * BURADA uygulanır, bkz. {@link DeliveryNoteService#approve}) -[GİB'e Gönder]-&gt; ONAYLANDI
 * (integratorSentAt dolar, "gönderildi/cevap bekleniyor" alt-durumu) -[Sorgula]-&gt;
 * GIB_ONAYLANDI | KISMI_ONAYLANDI | GIB_REDDEDILDI. KAYDEDILDI -[Reddet]-&gt; TASLAK (stok
 * YOKTUR, reverseStock ÇAĞRILMAZ); ONAYLANDI/HATA_ALINDI -[Taslağa Geri Al]-&gt; TASLAK (stok
 * VARDIR, reverseStock çağrılır).
 */
public enum DeliveryNoteState {
    TASLAK,
    KAYDEDILDI,
    ONAYLANDI,
    HATA_ALINDI,
    GIB_ONAYLANDI,
    KISMI_ONAYLANDI,
    GIB_REDDEDILDI
}
