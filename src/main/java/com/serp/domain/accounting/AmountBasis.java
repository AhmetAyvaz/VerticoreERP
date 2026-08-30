package com.serp.domain.accounting;

public enum AmountBasis {
    NET_TOTAL,
    VAT_TOTAL,
    GRAND_TOTAL,
    /** bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
     * EKRANLARI REFACTORING" master prompt bölüm 4 - STMM Ters Kaydı (153/621): satış fiyatı
     * DEĞİL, kalemlerin BİRİM STOK MALİYETİ × miktar toplamı (V44). */
    COST_TOTAL,

    // -----------------------------------------------------------------------------------------
    // bkz. PROGRESS madde 114 (System Refactoring) bölüm 4 - Tahsilat/Ödeme kural motoru
    // "tam rip-out". Bu tutarlar PostingContext.extraFields'a PaymentController tarafından
    // yazılır (iş kuralı hesabı sunucuda kalır - bkz. PaymentController#computeAmounts -
    // yalnızca hesap/satır EŞLEMESİ artık koda gömülü değil, posting_rules tablosundan gelir).
    // -----------------------------------------------------------------------------------------
    /** Carinin (120/320) hareket ettiği BRÜT tutar - komisyon/masraf öncesi. */
    GROSS_AMOUNT,
    /** Kasa/Banka/POS hesabının GERÇEKTEN hareket ettiği net tutar (komisyon/masraf sonrası;
     * masraflı ödemede tutar+masraf+masrafKDV toplamı). */
    NET_CASH_AMOUNT,
    /** POS komisyon gideri. */
    COMMISSION_AMOUNT,
    /** POS komisyonu üzerinden hesaplanan KDV. */
    COMMISSION_VAT_AMOUNT,
    /** Banka havale/EFT masrafı. */
    BANK_FEE_AMOUNT,
    /** Banka masrafı üzerinden hesaplanan KDV. */
    BANK_FEE_VAT_AMOUNT,
    /** bkz. bölüm 3 - Cari Bakiyeden Fatura Kapama (Mahsup): mahsup edilen fatura tutarı. */
    OFFSET_AMOUNT
}
