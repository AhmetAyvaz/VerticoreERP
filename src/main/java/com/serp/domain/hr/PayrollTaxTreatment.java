package com.serp.domain.hr;

/** bkz. PayrollItemDefinition sınıf yorumu - yalnızca {@link PayrollItemType#EARNING} için
 * anlamlıdır (DEDUCTION her zaman net'ten düşer, SGK/GV'ye hiç dokunmaz). */
public enum PayrollTaxTreatment {
    /** Tamamı brüte eklenir, SGK + GV matrahına tabidir (fazla mesai/prim İLE AYNI). */
    TAXABLE,
    /** Tamamı SGK/GV matrahı DIŞINDA - doğrudan net ödemeye eklenir. */
    FULLY_EXEMPT,
    /** Yemek/Yol İLE AYNI desen: günlük istisna tavanı × çalışılan gün kadarı istisna
     * (doğrudan nete), kalanı brüte (SGK+GV'ye tabi) eklenir. */
    EXEMPT_WITH_DAILY_CAP
}
