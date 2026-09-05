package com.serp.domain.wms;

/** bkz. PROGRESS madde 141 - Depo'nun otomatik taslak WMS fişi tetikleme anı: ORDER (Sipariş
 * onaylandığında - bu Faz'da kullanılmaz, gelecekteki genişleme için hazır) | INVOICE (İrsaliye
 * oluşturulduğunda - bkz. {@code com.serp.service.wms.WmsAutoDraftListener}). */
public enum WmsTriggerType {
    ORDER,
    INVOICE
}
