package com.serp.events;

/** bkz. serp-spec.md SS12 (Webhook Altyapisi) ve SS15 ek gorev 14/15. */
public enum DomainEventType {
    INVOICE_CREATED,
    STOCK_LOW,
    DELIVERY_NOTE_OVERDUE,
    CHECK_DUE_SOON,
    RETURN_APPROVED,
    /** bkz. PROGRESS madde 141 - WMS otomatik taslak tetikleme: bir İrsaliye oluşturulduğunda
     * (staging açık depoda) arka planda TASLAK WmsInboundHeader/WmsOutboundHeader doğurur
     * (bkz. {@code com.serp.service.wms.WmsAutoDraftListener}). Mevcut İrsaliye/muhasebe akışı
     * BU EVENT'İN yayınından TAMAMEN bağımsızdır (best-effort, after-commit, hata yutulur). */
    DELIVERY_NOTE_CREATED
}
