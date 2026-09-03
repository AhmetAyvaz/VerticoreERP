package com.serp.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * bkz. PROGRESS madde 131 (test.md CODE-01 / LOGIC-11) - KDV oranı → TDHP alt hesap eki
 * çözümünün TEK kaynağı. Eskiden {@code RATE_SUFFIX} haritası hem {@link VatRateAccountRouter}
 * hem {@code PricingAccountingBridge}'de tekrar ediliyordu ve yalnızca {0,1,8,10,18,20}
 * oranlarını tanıyordu; %5, %2 gibi bir oran ya da hesap planında olmayan bir alt hesap
 * SESSİZCE {@code .01}'e düşüyordu.
 *
 * <p>Artık her tam-sayı oran için ek {@code String.format("%02d", oran)}'dır (0→"00", 5→"05",
 * 37→"37"). Çağıran, üretilen kodun hesap planında var olup olmadığını kontrol edip yoksa
 * {@code .01} fallback + UYARI logu bırakır.
 */
public final class VatSubAccounts {

    private VatSubAccounts() {}

    /** {@code ratePercent} → 2 haneli alt hesap eki. null → "00". */
    public static String suffix(BigDecimal ratePercent) {
        int rate = ratePercent == null ? 0 : ratePercent.setScale(0, RoundingMode.HALF_UP).intValue();
        if (rate < 0) {
            rate = 0;
        }
        return rate < 100 ? String.format("%02d", rate) : Integer.toString(rate);
    }

    /** {@code baseCode + "." + suffix(rate)}. */
    public static String account(String baseCode, BigDecimal ratePercent) {
        return baseCode + "." + suffix(ratePercent);
    }
}
