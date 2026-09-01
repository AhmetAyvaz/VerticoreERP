package com.serp.domain.order;

/**
 * bkz. PROGRESS madde 116 bölüm 5/12. Satış Siparişi yaşam döngüsü.
 *
 * <pre>
 *   DRAFT             -> PENDING_APPROVAL / CANCELLED
 *   PENDING_APPROVAL  -> APPROVED / DRAFT (reddet) / CANCELLED
 *   APPROVED          -> PARTIALLY_FULFILLED / FULFILLED / CANCELLED
 *   PARTIALLY_FULFILLED -> FULFILLED / CANCELLED
 *   FULFILLED         -> (terminal - geri dönüş YOK)
 *   CANCELLED         -> (terminal)
 * </pre>
 *
 * APPROVED'a geçişte {@code qty_reserved} artırılır; iptalde kalan (henüz sevk edilmemiş)
 * rezervasyon çözülür. PARTIALLY_FULFILLED: {@code 0 < Σ dispatched_quantity < Σ quantity};
 * FULFILLED: {@code Σ dispatched_quantity >= Σ quantity}.
 */
public enum SalesOrderStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    PARTIALLY_FULFILLED,
    FULFILLED,
    CANCELLED
}
