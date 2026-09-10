package com.serp.service;

import com.serp.service.PricingCalculator.LineTotals;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * bkz. PROGRESS madde 116 - Teklif/Sipariş kalem ve dip toplam hesabı. Fatura tarafındaki
 * {@link PricingCalculator} motorunu kullanır (tek {@code discount_rate} → discount1).
 */
public final class OrderPricing {

    private OrderPricing() {}

    /** Tek satır: net (KDV hariç), vat, grand. */
    public static LineTotals line(BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountRate, BigDecimal vatRate) {
        return PricingCalculator.computeLine(
                nz(quantity), nz(unitPrice), nz(discountRate), null, null, nz(vatRate));
    }

    /** bkz. PROGRESS madde 131 (test.md GAP-02) - discount2 (2. kademe %) + discountAmount (TL). */
    public static LineTotals line(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountRate,
            BigDecimal discount2,
            BigDecimal discountAmount,
            BigDecimal vatRate) {
        return PricingCalculator.computeLine(
                nz(quantity), nz(unitPrice), nz(discountRate), nz(discount2), nz(discountAmount), nz(vatRate));
    }

    /** bkz. PROGRESS madde 157 - Satın Alma Siparişi: İsk 1→2→3 zinciri + İsk TL. */
    public static LineTotals line(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountRate,
            BigDecimal discount2,
            BigDecimal discount3,
            BigDecimal discountAmount,
            BigDecimal vatRate) {
        return PricingCalculator.computeLine(
                nz(quantity), nz(unitPrice), nz(discountRate), nz(discount2), nz(discount3), null,
                nz(discountAmount), nz(vatRate), BigDecimal.ONE);
    }

    /** Brüt (iskonto öncesi) satır tutarı - "Toplam İskonto" dip toplamı için. */
    public static BigDecimal gross(BigDecimal quantity, BigDecimal unitPrice) {
        return nz(quantity).multiply(nz(unitPrice)).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
