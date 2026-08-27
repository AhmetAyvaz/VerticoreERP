package com.serp.domain.deliverynote;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * bkz. {@link DeliveryNoteState} javadoc'u - kullanıcının E-Dönüşüm master promptu bölüm 3
 * "Backend Yetki Katmanında Birebir Uygula" talimatının merkezi guard'ı. Frontend'in gizlediği
 * aksiyonların TEKRAR, bağımsız olarak backend'de doğrulandığı TEK yer.
 */
public final class DeliveryNoteStateMachine {

    private DeliveryNoteStateMachine() {}

    private static final Map<DeliveryNoteState, Set<DeliveryNoteState>> EDGES = new EnumMap<>(DeliveryNoteState.class);

    static {
        EDGES.put(DeliveryNoteState.TASLAK, EnumSet.of(DeliveryNoteState.KAYDEDILDI));
        // KAYDEDILDI -> TASLAK (Reddet, stok YOK - reverseStock çağrılmaz) veya ONAYLANDI
        // (Onayla, stok BURADA uygulanır).
        EDGES.put(DeliveryNoteState.KAYDEDILDI, EnumSet.of(DeliveryNoteState.TASLAK, DeliveryNoteState.ONAYLANDI));
        // ONAYLANDI -> TASLAK (Taslağa Geri Al, stok VAR - reverseStock çağrılır), HATA_ALINDI
        // (gerçek entegratör HTTP hatası) veya doğrudan GİB sonuçlarından biri (Sorgula gerçek
        // gönderim yapmadan da - ör. göç edilen eski veri - çağrılabilsin diye geniş tutuldu).
        EDGES.put(
                DeliveryNoteState.ONAYLANDI,
                EnumSet.of(
                        DeliveryNoteState.TASLAK,
                        DeliveryNoteState.HATA_ALINDI,
                        DeliveryNoteState.GIB_ONAYLANDI,
                        DeliveryNoteState.KISMI_ONAYLANDI,
                        DeliveryNoteState.GIB_REDDEDILDI));
        // HATA_ALINDI -> TASLAK (stok geri alınır) veya ONAYLANDI (stok TEKRAR uygulanmadan
        // yeniden gönderim denemesi).
        EDGES.put(DeliveryNoteState.HATA_ALINDI, EnumSet.of(DeliveryNoteState.TASLAK, DeliveryNoteState.ONAYLANDI));
        // GIB_ONAYLANDI/KISMI_ONAYLANDI/GIB_REDDEDILDI TERMİNAL durumlardır - bu state
        // machine'in dışında AYRI belgeler (Faturalaştır, Kopyala/Yeni Taslak) üretilir.
    }

    public static boolean canTransition(DeliveryNoteState from, DeliveryNoteState to) {
        Set<DeliveryNoteState> allowed = EDGES.get(from);
        return allowed != null && allowed.contains(to);
    }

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
