package com.serp.domain.finance;

public enum CheckStatus {
    PORTFOYDE,
    TAHSILDE,
    /** bkz. AUDIT_REPORT.md v5 bulgu 4.3 - bir krediye/limite teminat olarak bankaya
     * REHİN VERİLDİĞİNDE kullanılır; {@code TAHSILDE}den (bankada TAHSİL SÜRECİNDE) farklıdır -
     * teminata verilen bir çek/senet henüz tahsile sunulmamıştır, yalnızca güvence gösterilmiştir.
     * Mali etkisi YOK (bkz. CheckNoteController - bu durum geçişinde hiçbir Yevmiye Fişi/bakiye
     * değişikliği tetiklenmez, yalnızca izlenebilirlik amaçlıdır). */
    TEMINATA_VERILDI,
    TAHSIL_EDILDI,
    CIRO_EDILDI,
    KARSILIKSIZ,
    IADE_EDILDI
}
