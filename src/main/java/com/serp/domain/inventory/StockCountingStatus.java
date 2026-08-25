package com.serp.domain.inventory;

/** bkz. "ÇOKLU PERSONEL DESTEKLİ STOK SAYIM MODÜLÜ" master prompt - Sayfa 1 (Stok Sayım
 * Fişleri Listesi) tablosunun "Durum" kolonu bu değerleri BİREBİR listeler; iş akışı:
 * SAYIMDA -&gt; (opsiyonel) DURDURULDU -&gt; SAYIMDA -&gt; ONAY_BEKLIYOR -&gt; TAMAMLANDI, veya
 * herhangi bir SAYIMDA/DURDURULDU noktasında CANCELLED (GÖREV'in tablosunda YOK ama madde
 * 87'den beri var olan "İptal Et" özelliği KALDIRILMADI - bkz. StockCountingService#cancel). */
public enum StockCountingStatus {
    SAYIMDA,
    DURDURULDU,
    ONAY_BEKLIYOR,
    TAMAMLANDI,
    CANCELLED
}
