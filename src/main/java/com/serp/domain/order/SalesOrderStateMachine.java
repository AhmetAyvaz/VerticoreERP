package com.serp.domain.order;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. {@link SalesOrderStatus} javadoc + PROGRESS madde 116 bölüm 12. Merkezî geçiş guard'ı
 * ({@link com.serp.domain.deliverynote.DeliveryNoteStateMachine} deseni). FULFILLED/CANCELLED
 * terminal; FULFILLED->APPROVED, FULFILLED->DRAFT, CANCELLED->APPROVED yasak.
 *
 * <p>PARTIALLY_FULFILLED <-> FULFILLED geçişleri sevkiyat/iptal sırasında miktar
 * yeniden hesaplandığında oluşur - bu yüzden ikisi arası çift yönlü serbesttir.
 */
public final class SalesOrderStateMachine {

    private SalesOrderStateMachine() {}

    private static final Map<SalesOrderStatus, Set<SalesOrderStatus>> EDGES =
            new EnumMap<>(SalesOrderStatus.class);

    static {
        EDGES.put(
                SalesOrderStatus.DRAFT,
                EnumSet.of(SalesOrderStatus.PENDING_APPROVAL, SalesOrderStatus.CANCELLED));
        EDGES.put(
                SalesOrderStatus.PENDING_APPROVAL,
                EnumSet.of(
                        SalesOrderStatus.APPROVED,
                        SalesOrderStatus.DRAFT,
                        SalesOrderStatus.CANCELLED));
        EDGES.put(
                SalesOrderStatus.APPROVED,
                EnumSet.of(
                        SalesOrderStatus.PARTIALLY_FULFILLED,
                        SalesOrderStatus.FULFILLED,
                        SalesOrderStatus.CANCELLED));
        EDGES.put(
                SalesOrderStatus.PARTIALLY_FULFILLED,
                EnumSet.of(
                        SalesOrderStatus.FULFILLED,
                        SalesOrderStatus.APPROVED,
                        SalesOrderStatus.CANCELLED));
        // bkz. bölüm 12 - FULFILLED'dan KULLANICI aksiyonuyla APPROVED/DRAFT'a dönüş YASAK;
        // yalnızca (a) İPTAL ve (b) sevkiyat geri alındığında sistemin iç karşılanma-yeniden-
        // hesabı ({@code SalesOrderService.recomputeFulfillmentStatus} - bu guard'ı KULLANMAZ).
        EDGES.put(
                SalesOrderStatus.FULFILLED,
                EnumSet.of(SalesOrderStatus.PARTIALLY_FULFILLED, SalesOrderStatus.CANCELLED));
    }

    public static boolean canTransition(SalesOrderStatus from, SalesOrderStatus to) {
        if (from == to) {
            return false;
        }
        Set<SalesOrderStatus> allowed = EDGES.get(from);
        return allowed != null && allowed.contains(to);
    }

    public static void assertTransition(SalesOrderStatus from, SalesOrderStatus to) {
        if (!canTransition(from, to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçersiz sipariş durum geçişi: " + from + " -> " + to + " (izinli: " + describe(from) + ")");
        }
    }

    private static String describe(SalesOrderStatus from) {
        Set<SalesOrderStatus> allowed = EDGES.get(from);
        return allowed == null || allowed.isEmpty() ? "hiçbir geçiş" : allowed.toString();
    }
}
