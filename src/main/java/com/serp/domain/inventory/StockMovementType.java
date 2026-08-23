package com.serp.domain.inventory;

public enum StockMovementType {
    FATURA_GIRIS,
    FATURA_CIKIS,
    MANUEL,
    TRANSFER,
    SAYIM,
    IRSALIYE_GIRIS,
    IRSALIYE_CIKIS,
    IRSALIYE_IPTAL,
    ARAC_YUKLEME,
    ARAC_SATIS,
    ARAC_MUTABAKAT_DUZELTME,
    IADE_GIRIS,
    IADE_CIKIS,
    FATURA_IPTAL,
    ACILIS,
    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 12 - Reddedilen (mal geri dönüyor) bir e-İrsaliye'nin çıkışı yapılmış
     * ürünlerinin `product.quarantineStock`a (SATILABİLİR stoğa DEĞİL) geri eklenmesi. */
    IRSALIYE_RED_KARANTINA,
    /** bkz. aynı bölüm - Kısmi Kabul'de "Giden Miktar - Kabul Edilen Miktar" farkının
     * `product.quarantineStock`a yazılması. */
    KISMI_KABUL_KARANTINA
}
