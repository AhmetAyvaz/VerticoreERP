package com.serp.domain.deliverynote;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ..." master prompt bölüm 1 - {@link
 * DeliveryNoteState} javadoc'undaki 5-statülük sadeleşmiş akışın merkezi guard'ı (önceki
 * 7-statülük sürümüyle AYNI mimari ilke - frontend'in gizlediği aksiyonların TEKRAR, bağımsız
 * olarak backend'de doğrulandığı TEK yer).
 */
public final class DeliveryNoteStateMachine {

    private DeliveryNoteStateMachine() {}

    private static final Map<DeliveryNoteState, Set<DeliveryNoteState>> EDGES = new EnumMap<>(DeliveryNoteState.class);

    static {
        EDGES.put(DeliveryNoteState.TASLAK, EnumSet.of(DeliveryNoteState.GONDERIME_HAZIR));
        EDGES.put(
                DeliveryNoteState.GONDERIME_HAZIR,
                EnumSet.of(
                        DeliveryNoteState.TASLAK,
                        DeliveryNoteState.KESINLESTI,
                        DeliveryNoteState.REDDEDILDI,
                        // bkz. DeliveryNoteState javadoc'u (V65) - gerçek entegratör HTTP
                        // çağrısı başarısız olursa buraya düşer.
                        DeliveryNoteState.HATA_ALINDI));
        // bkz. DeliveryNoteState javadoc'u (V65) - HATA_ALINDI artık GERÇEK bir üreticiye
        // sahip: kullanıcı ya TASLAK'a çekip (stok geri alınır) belgeyi düzenler, ya da
        // GONDERIME_HAZIR'a dönüp (stok TEKRAR uygulanmadan) gönderimi tekrar dener.
        EDGES.put(
                DeliveryNoteState.HATA_ALINDI,
                EnumSet.of(DeliveryNoteState.TASLAK, DeliveryNoteState.GONDERIME_HAZIR));
        // KESINLESTI/REDDEDILDI TERMİNAL durumlardır - bu state machine'in dışında AYRI belgeler
        // (Faturalaştır) veya salt-okunur görünümler (Hatalı/Eksik Listesi) üretilir/açılır.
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
