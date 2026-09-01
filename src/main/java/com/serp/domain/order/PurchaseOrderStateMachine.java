package com.serp.domain.order;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * bkz. {@link PurchaseOrderStatus} javadoc + PROGRESS madde 116 bölüm 19.
 * {@link SalesOrderStateMachine} ile simetrik (PARTIALLY_RECEIVED ekseni).
 */
public final class PurchaseOrderStateMachine {

    private PurchaseOrderStateMachine() {}

    private static final Map<PurchaseOrderStatus, Set<PurchaseOrderStatus>> EDGES =
            new EnumMap<>(PurchaseOrderStatus.class);

    static {
        EDGES.put(
                PurchaseOrderStatus.DRAFT,
                EnumSet.of(PurchaseOrderStatus.PENDING_APPROVAL, PurchaseOrderStatus.CANCELLED));
        EDGES.put(
                PurchaseOrderStatus.PENDING_APPROVAL,
                EnumSet.of(
                        PurchaseOrderStatus.APPROVED,
                        PurchaseOrderStatus.DRAFT,
                        PurchaseOrderStatus.CANCELLED));
        EDGES.put(
                PurchaseOrderStatus.APPROVED,
                EnumSet.of(
                        PurchaseOrderStatus.PARTIALLY_RECEIVED,
                        PurchaseOrderStatus.FULFILLED,
                        PurchaseOrderStatus.CANCELLED));
        EDGES.put(
                PurchaseOrderStatus.PARTIALLY_RECEIVED,
                EnumSet.of(
                        PurchaseOrderStatus.FULFILLED,
                        PurchaseOrderStatus.APPROVED,
                        PurchaseOrderStatus.CANCELLED));
        // bkz. bölüm 19 - kullanıcı aksiyonuyla geri dönüş YASAK; iç karşılanma-yeniden-hesabı
        // ({@code PurchaseOrderService.recomputeFulfillmentStatus}) bu guard'ı kullanmaz.
        EDGES.put(
                PurchaseOrderStatus.FULFILLED,
                EnumSet.of(PurchaseOrderStatus.PARTIALLY_RECEIVED, PurchaseOrderStatus.CANCELLED));
    }

    public static boolean canTransition(PurchaseOrderStatus from, PurchaseOrderStatus to) {
        if (from == to) {
            return false;
        }
        Set<PurchaseOrderStatus> allowed = EDGES.get(from);
        return allowed != null && allowed.contains(to);
    }

    public static void assertTransition(PurchaseOrderStatus from, PurchaseOrderStatus to) {
        if (!canTransition(from, to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçersiz satın alma sipariş durum geçişi: " + from + " -> " + to
                            + " (izinli: " + describe(from) + ")");
        }
    }

    private static String describe(PurchaseOrderStatus from) {
        Set<PurchaseOrderStatus> allowed = EDGES.get(from);
        return allowed == null || allowed.isEmpty() ? "hiçbir geçiş" : allowed.toString();
    }
}
