package com.serp.util;

import java.math.BigDecimal;

/**
 * bkz. PROGRESS madde 131 (test.md CODE-06) - {@code nz()} / {@code strip()} / {@code isPositive()}
 * gibi BigDecimal yardımcıları onlarca serviste kopyalanmıştı; tek kaynak burası. Yeni kod bu
 * sınıfı kullanır; mevcut kopyalar kademeli olarak buraya yönlendirilir.
 */
public final class BigDecimals {

    private BigDecimals() {}

    /** null → {@link BigDecimal#ZERO}. */
    public static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** null → verilen varsayılan. */
    public static BigDecimal nz(BigDecimal v, BigDecimal fallback) {
        return v == null ? fallback : v;
    }

    /** v &gt; 0 (null güvenli). */
    public static boolean isPositive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    /** v &lt; 0 (null güvenli). */
    public static boolean isNegative(BigDecimal v) {
        return v != null && v.signum() < 0;
    }

    /** v == null || v == 0. */
    public static boolean isZero(BigDecimal v) {
        return v == null || v.signum() == 0;
    }

    /** İnsan-okunur düz gösterim (bilimsel notasyonsuz, sondaki sıfırlar atılmış). */
    public static String strip(BigDecimal v) {
        return nz(v).stripTrailingZeros().toPlainString();
    }

    /** a &amp; b'nin sayısal eşitliği (scale'den bağımsız, null güvenli). */
    public static boolean eq(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) == 0;
    }
}
