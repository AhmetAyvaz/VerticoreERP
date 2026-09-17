package com.serp.engine.token;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link VatRateSubAccountToken}/{@link
 * SpecialTaxSubAccountToken} ile BİREBİR aynı desen.
 *
 * <p>{@code posting_rule_lines.account_code} alanında {@code {PRODUCT_SUBACCOUNT_600}} biçiminde
 * kullanılabilen özel bir sistem değişkeni: "bu TDHP tabanının ({@code 600}/{@code 621}/{@code
 * 153}) ürün/ürün kategorisine göre alt hesabı". Belgenin ürün kırılımı ({@link
 * com.serp.engine.PostingContext#getProductAccountBreakdown()}) varsa {@link
 * com.serp.engine.ProductAccountRouter} bu satırı böler: önce ürün/kategori override'ına, override
 * yoksa (mevcut, DEĞİŞMEYEN) KDV-oranı formülüne/override'ına düşer. Kırılım yoksa güvenli
 * fallback: {@link com.serp.engine.VatRateAccountRouter}'a AYNEN delege edilir - sıfır davranış
 * farkı.
 *
 * <p>{@link VatRateSubAccountToken} gibi TEK bir hesaba çözülmez, bu yüzden bir {@link
 * AccountTokenResolverStrategy} DEĞİL, router'ın tanıdığı bir işarettir.
 */
public final class ProductSubAccountToken {

    private ProductSubAccountToken() {}

    private static final Pattern PATTERN = Pattern.compile("^\\{PRODUCT_SUBACCOUNT_(\\d{3})\\}$");

    /** Yevmiye Otomasyonu / doğrulama için bilinen token listesi. Frontend
     * {@code postingRuleConstants.ts} ACCOUNT_TOKENS ile eş. */
    public static final List<String> KNOWN = List.of(
            "{PRODUCT_SUBACCOUNT_600}", // Yurtiçi Satışlar
            "{PRODUCT_SUBACCOUNT_621}", // Satılan Ticari Mallar Maliyeti (STMM)
            "{PRODUCT_SUBACCOUNT_153}"  // Ticari Mallar
    );

    /** {@code {PRODUCT_SUBACCOUNT_600}} → {@code "600"}; token değilse {@code null}. */
    public static String baseOf(String accountCodeOrToken) {
        if (accountCodeOrToken == null) {
            return null;
        }
        Matcher m = PATTERN.matcher(accountCodeOrToken.trim());
        return m.matches() ? m.group(1) : null;
    }

    public static boolean isToken(String accountCodeOrToken) {
        return baseOf(accountCodeOrToken) != null;
    }
}
