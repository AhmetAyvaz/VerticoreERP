package com.serp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * bkz. PROGRESS madde 132 FAZ A / test_audit_results.md [TC-VERGI-003] - KDV kısmi tevkifatı
 * hesabı. Bir fatura kaleminin hesaplanan KDV'sinden, seçilen tevkifat kesri kadar tutar
 * ALICI tarafından (2 No.lu KDV Beyannamesi) beyan edilir; satıcı bu tutarı TAHSİL ETMEZ.
 *
 * <p>Alt sınır (KDV Genel Uygulama Tebliği I/C-2.1.3.4.1): işlemin KDV DAHİL bedeli
 * {@code VERGI_TEVKIFAT_ALT_SINIR}'ı aşmıyorsa tevkifat uygulanmaz.
 */
public final class WithholdingCalculator {

    private WithholdingCalculator() {}

    /**
     * @param lineVatAmount   kalemin hesaplanan KDV'si
     * @param lineVatInclusiveTotal kalemin KDV dahil tutarı (net + KDV) - alt sınır kontrolü için
     * @param numerator       tevkifat kesri payı (ör. 7)
     * @param denominator     tevkifat kesri paydası (ör. 10)
     * @param lowerLimit      tevkifat alt sınırı (KDV dahil); null/0 → sınır yok
     * @return tevkif edilen KDV tutarı (2 ondalık, HALF_UP); tevkifat yoksa {@link BigDecimal#ZERO}
     */
    public static BigDecimal withheldVat(
            BigDecimal lineVatAmount,
            BigDecimal lineVatInclusiveTotal,
            Integer numerator,
            Integer denominator,
            BigDecimal lowerLimit) {
        if (lineVatAmount == null || lineVatAmount.signum() <= 0
                || numerator == null || numerator <= 0
                || denominator == null || denominator <= 0) {
            return BigDecimal.ZERO;
        }
        if (lowerLimit != null && lowerLimit.signum() > 0
                && lineVatInclusiveTotal != null
                && lineVatInclusiveTotal.compareTo(lowerLimit) < 0) {
            return BigDecimal.ZERO;
        }
        return lineVatAmount
                .multiply(BigDecimal.valueOf(numerator))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }
}
