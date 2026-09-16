package com.serp.engine.token;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - {@link VatRateSubAccountToken}
 * ile BİREBİR aynı desen.
 *
 * <p>{@code posting_rule_lines.account_code} alanında {@code {SPECIAL_TAX_SUBACCOUNT_360}}
 * biçiminde kullanılabilen özel bir sistem değişkeni: "bu TDHP tabanının ({@code 360}) hangi
 * Özel Vergi Tanımı'na göre alt hesabı". Belgenin ÖTV kırılımı ({@link
 * com.serp.engine.PostingContext#getSpecialTaxBreakdown()}) varsa {@link
 * com.serp.engine.SpecialTaxAccountRouter} bu satırı her tanım için ayrı bir yevmiye satırına
 * böler (ör. {@code 360.05} / {@code 360.07} - tanımın kendi {@code accountCode}'una göre);
 * kırılım yoksa güvenli fallback {@code taban + ".05"}.
 *
 * <p>{@link VatRateSubAccountToken} gibi TEK bir hesaba çözülmez, bu yüzden bir {@link
 * AccountTokenResolverStrategy} DEĞİL, router'ın tanıdığı bir işarettir. Yevmiye Otomasyonu
 * ekranında "Sistem Değişkenleri" grubunda görünür.
 */
public final class SpecialTaxSubAccountToken {

    private SpecialTaxSubAccountToken() {}

    private static final Pattern PATTERN = Pattern.compile("^\\{SPECIAL_TAX_SUBACCOUNT_(\\d{3})\\}$");

    /** Yevmiye Otomasyonu / doğrulama için bilinen token listesi. Frontend
     * {@code postingRuleConstants.ts} ACCOUNT_TOKENS ile eş. */
    public static final List<String> KNOWN = List.of(
            "{SPECIAL_TAX_SUBACCOUNT_360}" // ÖTV/ÖİV Karşılığı Borçlar
    );

    /** {@code {SPECIAL_TAX_SUBACCOUNT_360}} → {@code "360"}; token değilse {@code null}. */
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
