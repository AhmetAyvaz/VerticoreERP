package com.serp.domain.company;

/** PHASE 1 (Muhasebe Altyapısı) — bkz. PHASE 0 raporu §7 (Mali Yıl). */
public enum FiscalYearStatus {
    /** Normal muhasebe işlemleri (fiş oluşturma/postalama) yapılabilir. */
    OPEN,
    /** Normal kullanıcı değişiklik yapamaz; yalnızca Admin/Manager yeniden açabilir (reopen). */
    CLOSED,
    /** Hiçbir muhasebe kaydı değiştirilemez/silinemez/postalanamaz. */
    LOCKED
}
