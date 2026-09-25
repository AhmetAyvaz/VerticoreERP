package com.serp.domain.wms;

/** bkz. PROGRESS madde 141 - Sevkiyat (WMS Outbound) fiş durumları. */
public enum WmsOutboundStatus {
    PENDING,
    STAGED,
    /** Toplama listesi açıldı, mal raflardan toplanıyor. */
    PICKING,
    /** Toplama tamam (sevke/paketlemeye hazır). */
    PICKED,
    PACKED,
    DISPATCHED,
    CANCELLED
}
