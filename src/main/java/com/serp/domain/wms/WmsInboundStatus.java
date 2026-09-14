package com.serp.domain.wms;

/** bkz. PROGRESS madde 141 - Mal Kabul (WMS Inbound) fiş durumları. */
public enum WmsInboundStatus {
    PENDING,
    PARTIAL,
    COMPLETED,
    /** bkz. PROGRESS madde 180 - canlı bulgu: en az bir kalemde kabul edilen miktar beklenen
     * miktarı AŞTI (depo görevlisi açık "Fazla Kabul" onayıyla bilinçli olarak izin verdi -
     * bkz. WmsInboundService#scanBarcode allowOverReceipt). PARTIAL'ın (eksik teslimat) simetriği;
     * COMPLETED'a sessizce katılmaz, ayrı ve görünür bir durum olarak kalır. */
    OVER_RECEIVED,
    CANCELLED
}
