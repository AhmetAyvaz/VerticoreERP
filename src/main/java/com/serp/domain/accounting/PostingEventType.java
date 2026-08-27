package com.serp.domain.accounting;

public enum PostingEventType {
    SALES_INVOICE_APPROVED,
    PURCHASE_INVOICE_APPROVED,
    SALES_RETURN_APPROVED,
    PURCHASE_RETURN_APPROVED,
    SALES_INVOICE_CANCELLED,
    PURCHASE_INVOICE_CANCELLED,
    /** bkz. {@link com.serp.service.FiscalYearClosingService} - Fiscal Year kapanışında
     * üretilen KAPANIS fişinin `source_event`i; `source_document_id` o Mali Yıl'ın id'sidir -
     * bu ikisi birlikte "bu Mali Yıl için zaten bir kapanış fişi üretildi mi" sorusunu
     * idempotent şekilde yanıtlamak için kullanılır (bkz. o servisin javadoc'u). */
    FISCAL_YEAR_CLOSED,
    /** bkz. "SERP Finans, Kasa/Banka, POS..." master prompt bolum 4 -
     * {@link com.serp.service.FinanceJournalPostingService}'in Tahsilat/Odeme Girisi'nden
     * urettigi otomatik fisler (Nakit/Havale-EFT/Kredi Karti-POS, komisyonlu/masrafli veya
     * duz); {@code sourceDocumentId} ilgili {@code payments.id}'dir. */
    FINANCE_PAYMENT_POSTED,
    /** bkz. ayni GOREV bolum 3 - Cek/Senet'in TAHSIL_EDILDI'ye gecisinde uretilen otomatik
     * virman fisi ([Secilen Kasa/Banka] BORC / 101 Alinan Cekler ALACAK);
     * {@code sourceDocumentId} ilgili {@code checks_notes.id}'dir. */
    CHECK_NOTE_COLLECTED,
    /** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C - "[⚡ Finansa Tahakkuk
     * Ettir]" butonuyla üretilen Toplu Maaş Tahakkuk Fişi; {@code sourceDocumentId} ilgili
     * {@code payroll_periods.id}'dir. */
    HR_PAYROLL_POSTED,
    /** bkz. AUDIT_REPORT.md bulgu 1.5 - "Stok Sayım Fark Fişleri Hiçbir Yevmiye Kaydı
     * Üretmiyor". {@link com.serp.service.StockCountingService#approve} onaylanmış bir sayımın
     * ürün bazlı farkları (Sayılan-Sistem) için üretir; {@code sourceDocumentId} ilgili
     * {@code stock_countings.id}'dir. */
    STOCK_COUNT_ADJUSTED,
    /** bkz. "KASA/BANKA İÇ TRANSFER (VİRMAN) VE YEVMİYE OTOMASYONU ENTEGRASYONU" master
     * promptu - {@link com.serp.service.InternalTransferService#create}'in ürettiği otomatik
     * fiş; {@code sourceDocumentId} ilgili {@code internal_transfers.id}'dir. */
    INTERNAL_TRANSFER_POSTED
}
