package com.serp.engine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - {@link VatBreakdownLine} ile
 * BİREBİR aynı desen, yalnızca kırılım boyutu KDV oranı değil {@code SpecialTaxDefinition.code}.
 * {@link PostingContext#getSpecialTaxBreakdown()} ile taşınır; {@link SpecialTaxAccountRouter}
 * yevmiye satırlarını tanım-bazlı alt hesaplara (360.05/360.07 gibi) bölmek için kullanır.
 *
 * @param specialTaxCode bu kırılımın ait olduğu {@code SpecialTaxDefinition.code} (null/boş -
 *                        ürün ÖTV'ye tabi değil, normalde breakdown'a hiç girmez)
 * @param amount          bu koddaki kalemlerin ÖTV tutarı toplamı
 */
public record SpecialTaxBreakdownLine(String specialTaxCode, BigDecimal amount) {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    /**
     * Kalem-bazlı (kod, tutar) girdilerini {@code specialTaxCode}'a göre gruplar; sonuç kod
     * ALFABETİK sırada döner (yevmiye fişinde deterministik satır sırası). Girdi boşsa boş liste.
     */
    public static List<SpecialTaxBreakdownLine> group(List<SpecialTaxBreakdownLine> perLine) {
        if (perLine == null || perLine.isEmpty()) {
            return List.of();
        }
        Map<String, BigDecimal> byCode = new LinkedHashMap<>();
        for (SpecialTaxBreakdownLine e : perLine) {
            if (e.specialTaxCode() == null || e.specialTaxCode().isBlank() || nz(e.amount()).signum() == 0) {
                continue;
            }
            byCode.merge(e.specialTaxCode(), nz(e.amount()), BigDecimal::add);
        }
        List<String> codes = new ArrayList<>(byCode.keySet());
        codes.sort(String::compareTo);
        List<SpecialTaxBreakdownLine> out = new ArrayList<>();
        for (String code : codes) {
            out.add(new SpecialTaxBreakdownLine(code, byCode.get(code)));
        }
        return out;
    }
}
