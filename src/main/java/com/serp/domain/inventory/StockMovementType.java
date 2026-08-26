package com.serp.domain.inventory;

public enum StockMovementType {
    FATURA_GIRIS,
    FATURA_CIKIS,
    MANUEL,
    TRANSFER,
    /** bkz. "BARKODLU STOK SAYIM VE FARK ONAY EKRANLARI" master prompt - `StockCountingService
     * #approve`'un onaylanmış bir sayımın farklarını (Sayılan-Sistem) düzeltirken kullandığı
     * jenerik tür; yön (Fark&lt;0 "Sayım Fire/Eksiği Fişi" -&gt; recordOut, Fark&gt;0 "Sayım
     * Fazlası Fişi" -&gt; recordIn) FATURA_GIRIS/FATURA_CIKIS gibi diğer hareketlerin AKSİNE
     * AYRI bir enum değeriyle DEĞİL, quantity_in/quantity_out ayrımıyla ifade edilir (bkz. o
     * servisin javadoc'u). */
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
    KISMI_KABUL_KARANTINA,
    /** bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt
     * bölüm 2.C.1 "STOK_CIKIS" - perakende kasa fişi satışı, `PosReceiptService#complete`. */
    POS_CIKIS,
    /** bkz. aynı GÖREV bölüm 3.B "Fiş İptal" - "STOK_GIRIS" (ters kayıt), `PosReceiptService#cancel`. */
    POS_IPTAL
}
