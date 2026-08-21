package com.serp.domain.user;

public enum UserRole {
    ADMIN,
    /** bkz. GÖREV bölüm 2.A - Musteri/Tedarikci Grup Yonetimi ve Kategori ekranlarina
     * erisimde ADMIN ile birlikte varsayilan olarak yetkili olan ikinci rol. */
    MANAGER,
    MUHASEBECI,
    SATIS_PERSONELI,
    DEPO_SORUMLUSU,
    KASIYER,
    SOFOR_SAHA_SATIS
}
