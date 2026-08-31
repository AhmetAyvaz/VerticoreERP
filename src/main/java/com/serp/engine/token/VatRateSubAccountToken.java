package com.serp.engine.token;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * bkz. PROGRESS madde 115 QA bulgusu (FINDING-26) - "Dinamik KDV Alt-Hesap Yönlendirmesi".
 *
 * <p>{@code posting_rule_lines.account_code} alanında {@code {VAT_SUBACCOUNT_600}} biçiminde
 * kullanılabilen özel bir sistem değişkeni: "bu TDHP tabanının ({@code 600}) KDV oranına göre
 * alt hesabı". Belgenin KDV oran kırılımı ({@link com.serp.engine.PostingContext#getVatBreakdown()})
 * varsa {@link com.serp.engine.VatRateAccountRouter} bu satırı her oran için ayrı bir yevmiye
 * satırına böler ({@code 600.00 / 600.01 / 600.10 / 600.20}); kırılım yoksa güvenli fallback
 * {@code taban + ".01"}.
 *
 * <p>Diğer {@code {...}} token'larından farklı olarak TEK bir hesaba çözülmez (birden çok satır
 * üretebilir), bu yüzden bir {@link AccountTokenResolverStrategy} DEĞİL, router'ın tanıdığı bir
 * işarettir. Yevmiye Otomasyonu ekranında "Sistem Değişkenleri" grubunda görünür - böylece
 * otomatik yevmiyeler ORADAN takip edilebilir (koda gömülü sessiz bir davranış değildir).
 */
public final class VatRateSubAccountToken {

    private VatRateSubAccountToken() {}

    private static final Pattern PATTERN = Pattern.compile("^\\{VAT_SUBACCOUNT_(\\d{3})\\}$");

    /** Yevmiye Otomasyonu / doğrulama için bilinen token listesi (satış/alış/iade akışlarının
     * kullandığı tabanlar). Frontend {@code postingRuleConstants.ts} ACCOUNT_TOKENS ile eş. */
    public static final List<String> KNOWN = List.of(
            "{VAT_SUBACCOUNT_600}", // Yurtiçi Satışlar
            "{VAT_SUBACCOUNT_391}", // Hesaplanan KDV
            "{VAT_SUBACCOUNT_153}", // Ticari Mallar (alış / iade girişi)
            "{VAT_SUBACCOUNT_191}", // İndirilecek KDV
            "{VAT_SUBACCOUNT_610}"  // Satıştan İadeler
    );

    /** {@code {VAT_SUBACCOUNT_600}} → {@code "600"}; token değilse {@code null}. */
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
