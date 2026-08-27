package com.serp.domain.parameter;

/**
 * bkz. GÖREV bölüm 1 (madde 45) - Numaratör Yönetimi'nin "Modül / Nesne"
 * seçimi. {@link #PRODUCT_STOCK_CODE}, {@link #PRODUCT_BARCODE} (madde 45) ve
 * {@link #WAREHOUSE_CODE} (madde 46) bu görevlerde gerçek üretim akışlarına
 * BAĞLANDI; kalanlar PRD'nin "Fatura, Sipariş, İrsaliye vb." örnekleriyle
 * tutarlı olarak ekranda TANIMLANABİLİR (admin bir numaratör oluşturup
 * canlı önizlemeyi görebilir) ama mevcut Fatura/İrsaliye/Yevmiye oluşturma
 * akışları bu görevde BİLİNÇLİ OLARAK eski `system_parameters`
 * (`*_NUMBERING_FORMAT`, `DocumentNumberingService`) tabanlı sistemde
 * bırakıldı - geniş regresyon riski taşıyan, bu PRD'nin somut/test edilebilir
 * kapsamı (asenkron barkod üretimi + EAN-13) dışında bir refactor olurdu
 * (bkz. PROGRESS.md madde 45.G, Faz 2 notu).
 */
public enum NumeratorObjectType {
    PRODUCT_STOCK_CODE,
    PRODUCT_BARCODE,
    SALES_INVOICE,
    PURCHASE_INVOICE,
    SALES_DELIVERY_NOTE,
    PURCHASE_DELIVERY_NOTE,
    JOURNAL_ENTRY,
    CUSTOMER_CODE,
    SUPPLIER_CODE,
    /** bkz. GÖREV bölüm 1 (madde 46) - Depo Kodu, `WarehouseService.create()`'te asenkron üretilir. */
    WAREHOUSE_CODE,
    /** bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 4.A) - diğer
     * SALES_INVOICE/PURCHASE_INVOICE değerlerinden FARKLI olarak (bkz. sınıf yorumu - onlar
     * hâlâ eski sisteme bağlı), bu ikisi GERÇEKTEN `ReturnController.create()`te TÜKETİLİR
     * (numaratör tanımlı değilse eski `DocumentNumberingService`e GRACEFUL olarak düşer). */
    SALES_RETURN,
    PURCHASE_RETURN,
    /** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
     * REFACTORING" bölüm 1 - Tahsilat/Ödeme Fişi. SALES_INVOICE/PURCHASE_INVOICE/JOURNAL_ENTRY
     * ile AYNI bilinçli kapsam kararı (bkz. sınıf yorumu): admin ekranda TANIMLANABİLİR/
     * ÖNİZLENEBİLİR, ama `Payment` entity'sinin kendi bir `paymentNumber` alanı henüz
     * OLMADIĞINDAN (bkz. PaymentController/PaymentDto - kayıtlar şu an yalnızca DB id'siyle
     * anılır) `PaymentController#create`e BAĞLANMADI - bu, geniş regresyon riski taşıyan ayrı
     * bir görev (yeni alan + migration + tüm Tahsilat akışının numaratöre taşınması). */
    PAYMENT
}
