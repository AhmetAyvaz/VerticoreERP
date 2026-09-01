package com.serp.domain.order;

/**
 * bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş master promptu) bölüm 4 ve 20 - Satış
 * Teklifi VE Satın Alma Teklifi AYNI 7 durumlu yaşam döngüsünü paylaşır (tek enum).
 *
 * <pre>
 *   DRAFT   ->  SENT / CANCELLED
 *   SENT    ->  ACCEPTED / REJECTED / EXPIRED / CANCELLED
 *   ACCEPTED -> CONVERTED_TO_ORDER / CANCELLED
 *   REJECTED / EXPIRED -> CANCELLED   (yeniden SENT'e de dönebilir - revizyon)
 *   CONVERTED_TO_ORDER -> (terminal)
 *   CANCELLED -> (terminal)
 * </pre>
 *
 * Teklif hiçbir durumda stok rezerve etmez / {@code qty_reserved} / {@code qty_on_way} /
 * {@code current_stock} / cari bakiye değiştirmez.
 */
public enum OfferStatus {
    DRAFT,
    SENT,
    ACCEPTED,
    REJECTED,
    EXPIRED,
    CONVERTED_TO_ORDER,
    CANCELLED
}
