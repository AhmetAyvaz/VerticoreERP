package com.serp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-050 / TC-VERGI-052]) - ÖTV / ÖİV / Konaklama Vergisi hesabı.
 *
 * <ul>
 *   <li><b>ÖTV / ÖİV:</b> {@code net × oran% + anaBirimMiktarı × maktuTutar}. ÖTV <b>KDV matrahına
 *       DAHİL</b>: KDV = (net + ÖTV) × KDV oranı.</li>
 *   <li><b>Konaklama Vergisi (%2):</b> konaklama hizmet bedeli (KDV hariç) üzerinden; <b>KDV
 *       matrahına DAHİL DEĞİL</b>, faturada ayrı satır.</li>
 * </ul>
 */
public final class SpecialTaxCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private SpecialTaxCalculator() {}

    /** Bir kalemin ÖTV/ÖİV tutarı (KDV matrahına eklenmeden ÖNCE hesaplanır). */
    public static BigDecimal lineSpecialTax(BigDecimal lineNet, BigDecimal baseUnitQuantity,
            BigDecimal ratePercent, BigDecimal fixedPerUnit) {
        BigDecimal nispi = nz(lineNet).multiply(nz(ratePercent)).divide(HUNDRED, 4, RoundingMode.HALF_UP);
        BigDecimal maktu = nz(baseUnitQuantity).multiply(nz(fixedPerUnit));
        return nispi.add(maktu).setScale(2, RoundingMode.HALF_UP);
    }

    /** KDV = (net + ÖTV) × KDV oranı. */
    public static BigDecimal vatOnNetPlusSpecial(BigDecimal lineNet, BigDecimal specialTax, BigDecimal vatRatePercent) {
        return nz(lineNet).add(nz(specialTax)).multiply(nz(vatRatePercent))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** Konaklama vergisi = matrah × oran (matrah: konaklama hizmet bedeli KDV hariç). */
    public static BigDecimal accommodationTax(BigDecimal baseAmount, BigDecimal ratePercent) {
        return nz(baseAmount).multiply(nz(ratePercent)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
