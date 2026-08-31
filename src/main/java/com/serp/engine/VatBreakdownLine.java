package com.serp.engine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - bir belgenin (fatura/iade) KDV oranına
 * göre kırılmış matrah/KDV/maliyet toplamı. {@link PostingContext#getVatBreakdown()} ile
 * taşınır; {@link VatRateAccountRouter} yevmiye satırlarını oran-bazlı alt hesaplara
 * ({@code 600.01/600.10/600.20}, {@code 391.xx}, {@code 191.xx}, {@code 153.xx},
 * {@code 610.xx}) bölmek için kullanır.
 *
 * @param vatRatePercent KDV oranı yüzde olarak (0, 1, 10, 20 ...)
 * @param netAmount      bu orandaki kalemlerin matrah toplamı
 * @param vatAmount      bu orandaki kalemlerin hesaplanan KDV toplamı
 * @param costAmount     bu orandaki kalemlerin stok maliyeti toplamı (yalnızca satış iadesinde
 *                       kullanılır; diğer akışlarda 0)
 */
public record VatBreakdownLine(
        BigDecimal vatRatePercent, BigDecimal netAmount, BigDecimal vatAmount, BigDecimal costAmount) {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    /**
     * Kalem-bazlı (oran, net, kdv, maliyet) girdilerini KDV oranına göre gruplar; sonuç oran
     * ARTAN sırada döner (yevmiye fişinde deterministik satır sırası). Girdi boşsa boş liste.
     */
    public static List<VatBreakdownLine> group(List<VatBreakdownLine> perLine) {
        if (perLine == null || perLine.isEmpty()) {
            return List.of();
        }
        Map<BigDecimal, BigDecimal[]> byRate = new TreeMap<>();
        for (VatBreakdownLine e : perLine) {
            BigDecimal rate = normalizeRate(e.vatRatePercent());
            BigDecimal[] acc = byRate.computeIfAbsent(rate, k -> new BigDecimal[] {ZERO, ZERO, ZERO});
            acc[0] = acc[0].add(nz(e.netAmount()));
            acc[1] = acc[1].add(nz(e.vatAmount()));
            acc[2] = acc[2].add(nz(e.costAmount()));
        }
        List<VatBreakdownLine> out = new ArrayList<>();
        for (Map.Entry<BigDecimal, BigDecimal[]> en : byRate.entrySet()) {
            out.add(new VatBreakdownLine(en.getKey(), en.getValue()[0], en.getValue()[1], en.getValue()[2]));
        }
        return out;
    }

    /** "20.00" / "20" / "20.0" hepsini aynı gruba düşürmek için ölçeği sıfırlar (tam sayı oran). */
    private static BigDecimal normalizeRate(BigDecimal rate) {
        BigDecimal r = nz(rate).stripTrailingZeros();
        return r.scale() < 0 ? r.setScale(0) : r;
    }
}
