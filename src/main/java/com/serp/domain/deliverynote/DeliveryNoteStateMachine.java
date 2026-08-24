package com.serp.domain.deliverynote;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * bkz. "e-İRSALİYE KESİN STATE MACHINE VE DURUM BAZLI İŞ AKIŞI REFACTORING" master prompt
 * bölüm 4 - "Merkezi Backend State Guard": frontend'in gizlediği aksiyonların TEKRAR, bağımsız
 * olarak backend'de doğrulandığı TEK/MERKEZİ yer. Geçersiz bir geçiş denemesi (örn. TASLAK'tan
 * doğrudan GONDERIME_HAZIR'a, ya da REDDEDILDI'den KABUL_EDILDI'ye) {@link #assertTransition}
 * ile HTTP 400'e çevrilir - {@link DeliveryNoteState} enum'undaki 7 durum DIŞINDA hiçbir ara
 * durum/kısayol YOKTUR.
 */
public final class DeliveryNoteStateMachine {

    private DeliveryNoteStateMachine() {}

    private static final Map<DeliveryNoteState, Set<DeliveryNoteState>> EDGES = new EnumMap<>(DeliveryNoteState.class);

    static {
        EDGES.put(DeliveryNoteState.TASLAK, EnumSet.of(DeliveryNoteState.ONAY_BEKLIYOR));
        EDGES.put(DeliveryNoteState.ONAY_BEKLIYOR, EnumSet.of(DeliveryNoteState.GONDERIME_HAZIR, DeliveryNoteState.TASLAK));
        EDGES.put(DeliveryNoteState.GONDERIME_HAZIR, EnumSet.of(DeliveryNoteState.YOLDA_ALICI_ONAYI_BEKLENIYOR));
        EDGES.put(
                DeliveryNoteState.YOLDA_ALICI_ONAYI_BEKLENIYOR,
                EnumSet.of(DeliveryNoteState.KABUL_EDILDI, DeliveryNoteState.KISMI_KABUL, DeliveryNoteState.REDDEDILDI));
        // KABUL_EDILDI/KISMI_KABUL/REDDEDILDI TERMİNAL durumlardır (bkz. GÖREV bölüm 3 Action
        // Matrix - bu üçünde de state DEĞİŞTİREN bir aksiyon YOKTUR; Faturalaştır/Hatalı-Eksik
        // Listesi/Yeni İrsaliye Oluştur ya AYRI bir belge - fatura/kopya irsaliye - üretir ya da
        // salt-okunur bir görünüm açar, BU state machine'in DIŞINDADIR).
    }

    public static boolean canTransition(DeliveryNoteState from, DeliveryNoteState to) {
        Set<DeliveryNoteState> allowed = EDGES.get(from);
        return allowed != null && allowed.contains(to);
    }

    /** bkz. GÖREV bölüm 4 - geçersiz geçiş denemeleri KESİN olarak HTTP 400 ile reddedilir
     * (diğer modüllerdeki 409/BusinessRuleViolationException kalıbının AKSİNE, GÖREV'in
     * literal "HTTP 400 ile reddetmeli" talimatına birebir uyulur - bkz. `ResponseStatusException`,
     * JournalEntryController.validateLines() ile AYNI kalıp). */
    public static void assertTransition(DeliveryNoteState from, DeliveryNoteState to) {
        if (!canTransition(from, to)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Geçersiz durum geçişi: " + from + " -> " + to + " (yalnızca " + describe(from) + " izinlidir)");
        }
    }

    private static String describe(DeliveryNoteState from) {
        Set<DeliveryNoteState> allowed = EDGES.get(from);
        return allowed == null || allowed.isEmpty() ? "hiçbir geçiş" : allowed.toString();
    }
}
