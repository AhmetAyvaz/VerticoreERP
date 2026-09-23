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
    SOFOR_SAHA_SATIS,
    /** test.md SIS-04 - kullanıcıya yalnızca ÖZEL (sistem dışı) rol(ler) atanmışsa. Eskiden bu durumda
     * sessizce SATIS_PERSONELI yazılıyor ve kullanıcı admin'in seçmediği o rolün ek yetkilerini kazanıyordu.
     * STANDARD'ın kendine ait hiçbir yetkisi yoktur - yetki yalnızca atanan rollerin izin ağacından gelir. */
    STANDARD
}
