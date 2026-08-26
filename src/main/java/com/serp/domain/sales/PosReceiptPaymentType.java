package com.serp.domain.sales;

/** bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt bölüm
 * 2.C "Ödeme Yöntemleri ve Karma Ödeme". `com.serp.domain.pos.PosPaymentType`'tan (eski, salt-
 * okunur `pos_sales` rapor tablosunun 5 değerli türü - YEMEK_KARTI/HEDIYE_CEKI/HAVALE dahil)
 * BİLİNÇLİ olarak AYRI - bu GÖREV yalnızca 3 değer istiyor, PARCALI (split) ise eski türde hiç
 * yok. */
public enum PosReceiptPaymentType {
    NAKIT,
    KREDI_KARTI,
    PARCALI
}
