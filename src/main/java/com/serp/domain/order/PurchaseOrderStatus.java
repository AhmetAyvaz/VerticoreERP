package com.serp.domain.order;

/**
 * bkz. PROGRESS madde 116 bölüm 17/19. Satın Alma Siparişi yaşam döngüsü - Satış Siparişiyle
 * simetrik, yalnızca ara durum adı farklı (PARTIALLY_RECEIVED / mal kabul ekseni).
 *
 * <pre>
 *   DRAFT             -> PENDING_APPROVAL / CANCELLED
 *   PENDING_APPROVAL  -> APPROVED / DRAFT (reddet) / CANCELLED
 *   APPROVED          -> PARTIALLY_RECEIVED / FULFILLED / CANCELLED
 *   PARTIALLY_RECEIVED -> FULFILLED / CANCELLED
 *   FULFILLED         -> (terminal)
 *   CANCELLED         -> (terminal)
 * </pre>
 *
 * APPROVED'a geçişte {@code qty_on_way} artırılır; iptalde kalan {@code qty_on_way} çözülür.
 * Mal kabul: {@code current_stock += received}, {@code qty_on_way -= received}.
 */
public enum PurchaseOrderStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    PARTIALLY_RECEIVED,
    FULFILLED,
    CANCELLED
}
