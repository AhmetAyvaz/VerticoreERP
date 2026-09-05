package com.serp.domain.inventory;

public enum StockMovementType {
    FATURA_GIRIS,
    FATURA_CIKIS,
    MANUEL,
    /** bkz. "DEPO TRANSFER FİŞİ MİMARİSİ..." master promptu bölüm 4 - Depolar arası transfer,
     * Çıkış Deposu bacağı ({@code StockTransferService#create}, recordOut). Eski, hiç
     * kullanılmayan tekil {@code TRANSFER} değerinin yerini alır (bkz. ERP Sistem Bütünlüğü
     * Denetimi bulgusu 1.3 - "tanımlı ama hiç kullanılmayan" placeholder idi). */
    TRANSFER_OUT,
    /** bkz. aynı bölüm - Giriş Deposu bacağı (recordIn), AYNI {@code unit_cost} ile. */
    TRANSFER_IN,
    /** bkz. aynı bölüm 3.6 "İptal/Silme Mantığı" - bir transfer fişi iptal edildiğinde iki
     * bacağın da (TRANSFER_OUT/TRANSFER_IN) ters kaydı - FATURA_CIKIS/FATURA_IPTAL desenindeki
     * gibi TEK bir "_IPTAL" türü, yön recordIn/recordOut çağrısıyla ayrılır. */
    TRANSFER_IPTAL,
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
    POS_IPTAL,
    /** bkz. PROGRESS madde 135 ([TC-DEPO-009]) - Fire / Zayi / İmha çıkışı. */
    FIRE_ZAYI,
    /** bkz. PROGRESS madde 137 - Merkezi Stok Fişi (açılış/manuel düzeltme + konsinye) hareketi.
     * Yön (giriş/çıkış) quantity_in/quantity_out ile ifade edilir; iptalde VOUCHER_IPTAL. */
    VOUCHER_IN,
    VOUCHER_OUT,
    VOUCHER_IPTAL,
    /** bkz. PROGRESS madde 141 - WMS Mal Kabul fişi tamamlandığında genel depo stoğu girişi. */
    WMS_KABUL,
    /** bkz. PROGRESS madde 141 - WMS Sevkiyat fişi sevk edildiğinde genel depo stoğu çıkışı. */
    WMS_SEVKIYAT,
    /** bkz. PROGRESS madde 141 - WMS Kabul/Sevkiyat fişi iptalinde ters kayıt. */
    WMS_IPTAL
}
