package com.serp.domain.accounting;

/**
 * PHASE 1 (Muhasebe Altyapısı) — bkz. PHASE 0 raporu CONFLICT #1 (onaylandı).
 * `JournalEntryType` (ACILIS/TAHSIL/TEDIYE/MAHSUP/KAPANIS/OTOMATIK, madde 47/48) ile
 * KARIŞTIRILMASIN — o fişin TÜRÜnü, bu ise fişin RAPORLARA DAHİL OLUP OLMADIĞINI
 * belirler. Yalnızca POSTED durumundaki fişler muhasebe raporlarına (Mizan/Bilanço/
 * Gelir Tablosu/Muavin/Yevmiye Defteri) dahil edilir.
 */
public enum JournalStatus {
    /** Henüz kesinleşmemiş, düzenlenebilir/silinebilir manuel fiş. Raporlara dahil DEĞİL. */
    DRAFT,
    /** Kesinleşmiş, raporlara dahil edilen fiş. Doğrudan düzenlenemez/silinemez (yalnızca
     * Ters Kayıt/Storno). OTOMATIK (faturadan üretilen) fişler DAİMA doğrudan POSTED olarak
     * oluşturulur — mevcut madde 46/48 davranışıyla BİREBİR tutarlı, semantik değişikliği yok. */
    POSTED,
    /** İptal edilmiş fiş. Raporlara dahil DEĞİL. */
    CANCELLED
}
