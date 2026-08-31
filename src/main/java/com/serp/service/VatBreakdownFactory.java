package com.serp.service;

import com.serp.engine.VatBreakdownLine;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - belge kalemlerinden KDV oranına göre
 * kırılmış matrah/KDV/maliyet toplamı üretir; {@link com.serp.engine.VatRateAccountRouter}
 * bunu yevmiye satırlarını oran-bazlı alt hesaplara ({@code 600.01/600.10/600.20},
 * {@code 391.xx}, {@code 191.xx}, {@code 153.xx}, {@code 610.xx}) bölmek için kullanır.
 *
 * <p>Satış/Satın Alma Faturası (onay + iptal) ve İade (satış + alış) akışları TEK bu yardımcı
 * üzerinden simetrik kırılım üretir.
 */
public final class VatBreakdownFactory {

    private VatBreakdownFactory() {}

    /** Tek belge kalemi için (KDV oranı %, matrah, hesaplanan KDV, stok maliyeti). */
    public record Line(BigDecimal vatRate, BigDecimal net, BigDecimal vat, BigDecimal cost) {}

    /** Kalem listesinden KDV oranına göre gruplanmış kırılımı üretir (oran artan sırada). */
    public static List<VatBreakdownLine> from(List<Line> lines) {
        List<VatBreakdownLine> perLine = new ArrayList<>();
        for (Line l : lines) {
            perLine.add(new VatBreakdownLine(
                    l.vatRate(),
                    l.net() == null ? BigDecimal.ZERO : l.net(),
                    l.vat() == null ? BigDecimal.ZERO : l.vat(),
                    l.cost() == null ? BigDecimal.ZERO : l.cost()));
        }
        return VatBreakdownLine.group(perLine);
    }
}
