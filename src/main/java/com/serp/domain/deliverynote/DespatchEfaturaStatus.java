package com.serp.domain.deliverynote;

/**
 * bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 12 - e-İrsaliye GİB+alıcı yanıtı simülasyon durum makinesi.
 * {@link com.serp.domain.common.EfaturaStatus} (Invoice) ile AYNI mimari ilke, ama alıcının
 * yanıtı üç farklı (Kabul/Kısmi Kabul/Red) olabildiğinden CONFIRMED/REJECTED ikilisi
 * yetmez, üç ayrı terminal durum vardır:
 *
 * <pre>
 * NONE --[GİB'e Gönder]--&gt; PENDING --[Alıcı: Tam Kabul]--&gt; ACCEPTED
 *                                  --[Alıcı: Kısmi Kabul]--&gt; PARTIALLY_ACCEPTED
 *                                  --[Alıcı: Red]--&gt; REJECTED
 * </pre>
 */
public enum DespatchEfaturaStatus {
    NONE,
    PENDING,
    ACCEPTED,
    PARTIALLY_ACCEPTED,
    REJECTED
}
