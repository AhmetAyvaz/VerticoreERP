package com.serp.domain.wms;

/** bkz. PROGRESS madde 141 - Depo'nun otomatik taslak WMS fişi tetikleme anı. Fiilen YALNIZCA {@link #INVOICE}
 * (İrsaliye/Fatura kesildiğinde - bkz. {@code com.serp.service.wms.WmsAutoDraftListener}) uygulanır.
 * {@link #ORDER} (Sipariş onaylandığında) hiç uygulanmadığından ekrandan kaldırıldı; {@code WarehouseService}
 * gelen ORDER değerini INVOICE'a çevirir, V222 mevcut kayıtları INVOICE yapar. Enum değeri yalnızca eski
 * verinin okunabilmesi için durur. */
public enum WmsTriggerType {
    ORDER,
    INVOICE
}
