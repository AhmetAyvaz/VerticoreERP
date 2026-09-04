package com.serp.domain.inventory;

/** bkz. PROGRESS madde 137 - stok fişi yaşam döngüsü (kesin 3 statü). */
public enum StockVoucherStatus {
    /** Stok / muhasebe / irsaliye etkisi YOK. Güncellenebilir / silinebilir. */
    DRAFT,
    /** Stok hareketi işlendi, birim maliyet mühürlendi, yevmiye + otomatik irsaliye doğdu. */
    APPROVED,
    /** Onaylı fiş iptal: ters stok hareketi + ters yevmiye kaydı. */
    CANCELLED
}
