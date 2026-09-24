package com.serp.domain.wms;

/** Depo bazlı "stok hareketi hangi belgede" kuralı (WMS zemini açıkken WMS fişini hangi belge doğurur):
 * DELIVERY_NOTE yalnız irsaliye, INVOICE yalnız fatura, FIRST_DOCUMENT ilk gelen belge (irsaliyeye bağlı
 * faturada ikinci hareket olmaz). ORDER eski veridir; {@code WarehouseService} FIRST_DOCUMENT'a çevirir. */
public enum WmsTriggerType {
    ORDER,
    INVOICE,
    DELIVERY_NOTE,
    FIRST_DOCUMENT
}
