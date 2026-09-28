package com.serp.domain.parameter.catalog;

import java.util.List;

/**
 * Yasal oran/eşikler: yıl içinde değişebildiği için kurulumda sorulmaz, Kontrol Paneli'nde de
 * görünmez; şirket "Yasal Oranlar ve Eşikler" ekranından tarih aralıklı değer girer
 * ({@code parameter_value}, COMPANY kapsamı). Değer belge/dönem tarihine göre çözülür.
 */
public final class LegalRates {
    private LegalRates() {}

    public static final List<String> KEYS = List.of(
            "VERGI_TEVKIFAT_ALT_SINIR", "TAX_BABS_THRESHOLD", "TAX_ACCOMMODATION_RATE",
            "ACCT_CORPORATE_TAX_RATE", "NOTE_REDISCOUNT_ANNUAL_RATE",
            "LEGAL_EARSIV_CANCEL_DAYS", "LEGAL_DECLINING_MAX_RATE");

    public static boolean is(String key) {
        return KEYS.contains(key);
    }
}
