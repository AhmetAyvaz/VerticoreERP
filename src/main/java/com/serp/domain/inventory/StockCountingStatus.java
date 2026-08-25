package com.serp.domain.inventory;

/** bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - iş akışı (bkz.
 * StockCounting.java sınıf yorumu): DRAFT -&gt; COMPLETED -&gt; APPROVED, veya herhangi bir
 * noktada CANCELLED. */
public enum StockCountingStatus {
    DRAFT,
    COMPLETED,
    APPROVED,
    CANCELLED
}
