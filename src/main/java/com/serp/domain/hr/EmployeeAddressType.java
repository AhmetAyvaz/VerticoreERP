package com.serp.domain.hr;

/** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
 * bölüm 2.A - "Adres Tipi (Ev, İş, Acil Durum)". Kurulum'da (bkz. madde 85) yönetilen
 * HR_DEPARTMENT/HR_JOB_TITLE/HR_EMPLOYMENT_TYPE/HR_LEAVE_TYPE'ın AKSİNE bu, admin tarafından
 * genişletilmesi istenmeyen (GÖREV yalnızca bu 3 sabit seçeneği tanımlıyor), kapalı bir küme -
 * bu yüzden master_data_items'a taşınmadı, sıradan bir Java enum olarak kaldı. */
public enum EmployeeAddressType {
    EV,
    IS,
    ACIL_DURUM
}
