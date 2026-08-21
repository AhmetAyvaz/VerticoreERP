package com.serp.domain.accounting;

/**
 * bkz. GÖREV bölüm 1 (madde 47) - Tek Düzen Hesap Planı hiyerarşi SEVİYESİ.
 * {@link ChartOfAccount#getAccountType()} (AKTIF/PASIF/GELIR/GIDER, mali
 * tablo sınıflandırması) ile KARIŞTIRILMASIN - tamamen ayrı bir kavramdır.
 * Excel Import ve manuel ekleme kısıtı (yalnızca ALT_HESAP, geçerli bir
 * ANA_HESAP ebeveyni zorunlu) bu alana dayanır.
 */
public enum AccountLevel {
    GRUP,
    SINIF,
    ANA_HESAP,
    ALT_HESAP
}
