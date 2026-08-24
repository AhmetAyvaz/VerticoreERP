package com.serp.domain.deliverynote;

/**
 * bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt
 * bölüm 1/2 - TEK ve MERKEZİ e-İrsaliye state machine'i. Eskiden bu yaşam döngüsü İKİ AYRI,
 * ortogonal alanla ({@code approvalStatus}: DRAFT/PENDING_APPROVAL/APPROVED + {@code
 * edespatchStatus}: NONE/SUBMITTING/PENDING/ACCEPTED/PARTIALLY_ACCEPTED/REJECTED/ERROR, bkz.
 * eski, artık SİLİNMİŞ `DespatchEfaturaStatus` enum'u) temsil ediliyordu; GÖREV'in AÇIK talimatıyla ("Database
 * ve Enum seviyesinde SADECE VE SADECE aşağıdaki 7 statü geçerlidir") TEK bir alana
 * (bu enum) birleştirildi.
 *
 * <p>bkz. GÖREV bölüm 1 "Kritik Mimari Kural" - SATIŞ (Direction.SALES) ve SATIN ALMA
 * (Direction.PURCHASE) için AYRI state machine'ler veya statü isimleri YOKTUR; ikisi de
 * BİREBİR aynı bu 7 durumu takip eder - yön yalnızca GİB'e fiilen gönderilmiş kayıtların
 * E-Dönüşüm menüsünde Giden/Gelen e-İrsaliye olarak FİLTRELENMESİNİ belirler.
 *
 * <p><b>Bilinçli kapsam kararı (kullanıcı onayıyla):</b> önceki bir görevde (bkz. PROGRESS.md
 * madde 64) eklenen ayrı "GİB'e Gönderiliyor" (SUBMITTING) ara-fazı ve "Hata Aldı" (ERROR,
 * GİB şema hatası) durumu bu GÖREV'in kesin 7 statülük listesinde YER ALMADIĞINDAN KALDIRILDI
 * (kullanıcıya soruldu, "evet kaldır" onayı alındı) - {@code GONDERIME_HAZIR} artık TEK bir
 * "[GİB'e Gönder]" adımıyla doğrudan {@code YOLDA_ALICI_ONAYI_BEKLENIYOR}'a geçer.
 *
 * <pre>
 * TASLAK --[Onaya Gönder]--&gt; ONAY_BEKLIYOR --[Onayla]--&gt; GONDERIME_HAZIR
 *   ↑                              │
 *   └──────────[Reddet]────────────┘
 *
 * GONDERIME_HAZIR --[GİB'e Gönder]--&gt; YOLDA_ALICI_ONAYI_BEKLENIYOR --[Sorgula]--&gt; KABUL_EDILDI
 *                                                                                  │─&gt; KISMI_KABUL
 *                                                                                  └─&gt; REDDEDILDI
 * </pre>
 */
public enum DeliveryNoteState {
    TASLAK,
    ONAY_BEKLIYOR,
    GONDERIME_HAZIR,
    YOLDA_ALICI_ONAYI_BEKLENIYOR,
    KABUL_EDILDI,
    KISMI_KABUL,
    REDDEDILDI
}
