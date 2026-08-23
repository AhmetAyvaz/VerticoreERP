package com.serp.domain.deliverynote;

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 12 - e-İrsaliye GİB+alıcı yanıtı simülasyon durum makinesi.
 * {@link com.serp.domain.common.EfaturaStatus} (Invoice) ile AYNI mimari ilke, ama alıcının
 * yanıtı üç farklı (Kabul/Kısmi Kabul/Red) olabildiğinden CONFIRMED/REJECTED ikilisi
 * yetmez, üç ayrı terminal durum vardır:
 *
 * <pre>
 * NONE --[GİB'e Gönder]--&gt; SUBMITTING --[GİB: Kabul Etti]--&gt; PENDING --[Alıcı: Tam Kabul]--&gt; ACCEPTED
 *                                                                     --[Alıcı: Kısmi Kabul]--&gt; PARTIALLY_ACCEPTED
 *                                                                     --[Alıcı: Red]--&gt; REJECTED
 *                                     --[GİB: Şema Hatası]--&gt; ERROR
 * </pre>
 *
 * bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 - SUBMITTING ("GİB'e
 * Gönderiliyor") ve ERROR ("Hata Aldı") YENİ eklendi; eskiden PENDING tek başına HEM
 * "GİB'e Gönderiliyor" HEM "Yolda/Alıcı Onayı Bekleniyor" durumlarını temsil ediyordu
 * (bkz. eski DeliveryNoteListPage.tsx sınıf yorumu) - artık bu iki fazın kesin AYRI birer
 * durumu var, tıpkı GÖREV'in 9 satırlık state machine tablosunun gerektirdiği gibi.
 */
public enum DespatchEfaturaStatus {
    NONE,
    SUBMITTING,
    PENDING,
    ACCEPTED,
    PARTIALLY_ACCEPTED,
    REJECTED,
    ERROR
}
