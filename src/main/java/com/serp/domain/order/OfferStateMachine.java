package com.serp.domain.order;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. {@link OfferStatus} javadoc'u + PROGRESS madde 116. Satış/Satın Alma Teklifi için
 * merkezî geçiş guard'ı - {@link com.serp.domain.deliverynote.DeliveryNoteStateMachine} ile
 * BİREBİR aynı desen (frontend'in gizlediği aksiyonlar backend'de bağımsız doğrulanır).
 */
public final class OfferStateMachine {

    private OfferStateMachine() {}

    private static final Map<OfferStatus, Set<OfferStatus>> EDGES = new EnumMap<>(OfferStatus.class);

    static {
        EDGES.put(OfferStatus.DRAFT, EnumSet.of(OfferStatus.SENT, OfferStatus.CANCELLED));
        EDGES.put(
                OfferStatus.SENT,
                EnumSet.of(
                        OfferStatus.ACCEPTED,
                        OfferStatus.REJECTED,
                        OfferStatus.EXPIRED,
                        OfferStatus.CANCELLED));
        // ACCEPTED -> CONVERTED_TO_ORDER yalnızca başarılı dönüşüm sonrası servis tarafından
        // yazılır (bkz. §4 "Teklif CONVERTED_TO_ORDER durumuna yalnızca başarılı dönüşüm
        // sonrasında geçirilmelidir").
        EDGES.put(OfferStatus.ACCEPTED, EnumSet.of(OfferStatus.CONVERTED_TO_ORDER, OfferStatus.CANCELLED));
        // Reddedilen/süresi dolan teklif revize edilip yeniden gönderilebilir.
        EDGES.put(OfferStatus.REJECTED, EnumSet.of(OfferStatus.SENT, OfferStatus.CANCELLED));
        EDGES.put(OfferStatus.EXPIRED, EnumSet.of(OfferStatus.SENT, OfferStatus.CANCELLED));
        // CONVERTED_TO_ORDER / CANCELLED terminal.
    }

    public static boolean canTransition(OfferStatus from, OfferStatus to) {
        Set<OfferStatus> allowed = EDGES.get(from);
        return allowed != null && allowed.contains(to);
    }

    public static void assertTransition(OfferStatus from, OfferStatus to) {
        if (!canTransition(from, to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçersiz teklif durum geçişi: " + from + " -> " + to + " (izinli: " + describe(from) + ")");
        }
    }

    private static String describe(OfferStatus from) {
        Set<OfferStatus> allowed = EDGES.get(from);
        return allowed == null || allowed.isEmpty() ? "hiçbir geçiş" : allowed.toString();
    }
}
