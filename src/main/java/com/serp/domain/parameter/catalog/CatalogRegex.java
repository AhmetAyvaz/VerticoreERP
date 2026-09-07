package com.serp.domain.parameter.catalog;

/** Katalog girişlerinde tekrar eden {@code regex} desenleri. */
final class CatalogRegex {

    private CatalogRegex() {}

    /** TDHP hesap kodu: 3 haneli ana kod + isteğe bağlı nokta-ayrık alt kırılımlar (ör. 120, 120.01, 153.10). */
    static final String ACCOUNT_CODE = "^\\d{3}(\\.\\d{1,3}){0,3}$";

    /** Boş VEYA ISO tarih (yyyy-MM-dd). */
    static final String DATE_OR_EMPTY = "^$|^\\d{4}-\\d{2}-\\d{2}$";

    /** Virgülle ayrık tamsayı listesi (ör. "0,1,10,20"). */
    static final String INT_CSV = "^\\d+(,\\d+)*$";

    /** 11 haneli TCKN/VKN benzeri. */
    static final String ELEVEN_DIGITS = "^\\d{11}$";
}
