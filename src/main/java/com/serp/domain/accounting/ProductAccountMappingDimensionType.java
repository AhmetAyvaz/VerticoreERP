package com.serp.domain.accounting;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı": {@link ProductAccountMapping} kaydının
 * hangi boyuta (hangi ürüne/kategoriye) özel bir hesap kodu tanımladığını belirtir. {@link
 * AccountMappingDimensionType}'ın CARI/CARI_GRUBU ile AYNI tek-seviye modeli - kategori
 * HİYERARŞİSİ yürünmez, yalnızca ürünün doğrudan kategorisi kontrol edilir.
 */
public enum ProductAccountMappingDimensionType {
    URUN,
    URUN_KATEGORISI
}
