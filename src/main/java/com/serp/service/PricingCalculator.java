package com.serp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Kalem/dip toplam hesaplarini tek yerden yapan yardimci sinif (bkz. SS1.3, SS2.3 "Kalemler, Dip Toplamlar"). */
public final class PricingCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private PricingCalculator() {}

    public record LineTotals(BigDecimal net, BigDecimal vat, BigDecimal grand) {}

    public static LineTotals computeLine(
            BigDecimal quantity, BigDecimal unitPrice, BigDecimal discount1, BigDecimal discount2, BigDecimal vatRate) {
        BigDecimal gross = quantity.multiply(unitPrice);
        BigDecimal afterDiscount1 = applyDiscount(gross, discount1);
        BigDecimal net = applyDiscount(afterDiscount1, discount2).setScale(2, RoundingMode.HALF_UP);
        BigDecimal vat = net.multiply(nz(vatRate)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return new LineTotals(net, vat, net.add(vat));
    }

    private static BigDecimal applyDiscount(BigDecimal amount, BigDecimal discountPercent) {
        if (discountPercent == null || discountPercent.signum() == 0) {
            return amount;
        }
        return amount.multiply(HUNDRED.subtract(discountPercent)).divide(HUNDRED, 6, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
