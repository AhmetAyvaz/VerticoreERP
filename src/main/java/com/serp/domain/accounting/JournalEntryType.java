package com.serp.domain.accounting;

/** bkz. GÖREV bölüm 3.A (madde 47) - Yevmiye Fişi'nin "Fiş Tipi" dropdown'u ACILIS/TAHSIL/
 * TEDIYE/MAHSUP/KAPANIS'tir (manuel akış); OTOMATIK bu dropdown'da GÖRÜNMEZ, yalnızca
 * {@link com.serp.service.JournalPostingService}'in (Fatura onayı/e-Fatura GİB onayı gibi
 * sistem olaylarından) ürettiği fişlere atanır. */
public enum JournalEntryType {
    ACILIS,
    TAHSIL,
    TEDIYE,
    MAHSUP,
    KAPANIS,
    OTOMATIK
}
