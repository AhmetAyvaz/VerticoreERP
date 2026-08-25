package com.serp.domain.accounting;

public enum AmountBasis {
    NET_TOTAL,
    VAT_TOTAL,
    GRAND_TOTAL,
    /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
     * EKRANLARI REFACTORING" master prompt bölüm 4 - STMM Ters Kaydı (153/621): satış fiyatı
     * DEĞİL, kalemlerin BİRİM STOK MALİYETİ × miktar toplamı (V44). */
    COST_TOTAL
}
