package com.serp.domain.parameter.catalog;

/**
 * bkz. test.md FP-01 - {@code system_parameters.module} kolonu için geçerli değerler tek yerde.
 * Kontrol Paneli sekmeleri bunların bir alt kümesini gösterir (HR/EDEFTER/PRICING kendi özel
 * ayar sayfalarından yönetilir veya hiç yüzeye çıkmaz).
 */
public enum ParameterModule {
    SALES,
    PURCHASE,
    INVENTORY,
    FINANCE,
    ACCOUNTING,
    HR,
    SYSTEM,
    EDEFTER,
    PRICING
}
