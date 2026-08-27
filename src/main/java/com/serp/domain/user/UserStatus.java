package com.serp.domain.user;

/** bkz. User.java `status` alanı - GÖREV bölüm 9.A "Statü (Aktif, Pasif, Davet Edildi,
 * Kilitli)" filtresi. `isActive` (eski, boolean) ile BİRLİKTE tutulur - eski alanı okuyan
 * hiçbir kod kırılmasın diye {@code isActive} silinmedi, ikisi UserService içinde
 * SENKRON tutulur (ACTIVE/INVITED -&gt; isActive=true, INACTIVE/LOCKED -&gt; isActive=false). */
public enum UserStatus {
    ACTIVE,
    INACTIVE,
    INVITED,
    LOCKED
}
