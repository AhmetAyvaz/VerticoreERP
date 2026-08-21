package com.serp.domain.common;

public enum AddressType {
    BILLING,
    SHIPPING,
    /** bkz. GÖREV bölüm 4.B - eski tek `is_default` bayrağının BILLING+SHIPPING'i AYNI ANDA temsil ettiği dönemden kalma (V15) - yeni formdan artık seçilemez, ama eski kayıtlarda hâlâ var olabilir. */
    BOTH,
    /** bkz. GÖREV bölüm 4.B - "Diğer" (yeni formun 3. seçeneği). */
    OTHER
}
