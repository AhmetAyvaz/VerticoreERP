package com.serp.service;

import java.math.BigDecimal;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-VERGI-171]) - VUK 459 nakit tevsik zorunluluğu.
 * Tevsik sınırı ve üzeri NAKİT tahsilat/ödeme banka/PTT üzerinden yapılmalıdır.
 */
public final class CashTevsikPolicy {

    private CashTevsikPolicy() {}

    public enum Outcome { OK, WARN, BLOCK }

    /**
     * @param paymentMethod ödeme yöntemi ("NAKIT" ise kontrol edilir)
     * @param amount        işlem tutarı
     * @param limit         ACCT_CASH_TEVSIK_LIMIT (null / ≤0 → kontrol yok)
     * @param policy        ACCT_CASH_TEVSIK_POLICY ("BLOCK" → engelle, aksi halde uyar)
     */
    public static Outcome evaluate(String paymentMethod, BigDecimal amount, BigDecimal limit, String policy) {
        if (!"NAKIT".equalsIgnoreCase(paymentMethod)) {
            return Outcome.OK;
        }
        if (limit == null || limit.signum() <= 0 || amount == null || amount.compareTo(limit) < 0) {
            return Outcome.OK;
        }
        return "BLOCK".equalsIgnoreCase(policy) ? Outcome.BLOCK : Outcome.WARN;
    }

    public static String message(BigDecimal limit) {
        return "VUK 459 — " + limit.stripTrailingZeros().toPlainString()
                + " TL ve üzeri tahsilat/ödeme banka/PTT üzerinden yapılmalıdır (nakitte özel usulsüzlük cezası).";
    }
}
