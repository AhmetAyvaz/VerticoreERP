package com.serp.domain.inventory;

/** bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu fiş türleri. */
public enum StockVoucherType {
    /** Konsinye giriş/çıkış - cari konsinye bakiyesi + otomatik Konsinye İrsaliyesi. */
    CONSIGNMENT,
    /** Fire / Zayi / İmha - stok çıkışı + zarar/gider yevmiyesi (+ KDV 30/c). */
    SCRAP,
    /** Depolar arası transfer - çıkış deposundan düş, hedef depoya ekle (yevmiye YOK). */
    TRANSFER,
    /** Sayım farkı (eksik/fazla) - Stok Sayım Panelinden otomatik TASLAK doğar. */
    COUNT_DIFF,
    /** Stok açılış / manuel düzeltme - yön (IN/OUT) toggle. */
    OPENING
}
