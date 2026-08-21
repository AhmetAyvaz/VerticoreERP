package com.serp.domain.parameter;

/**
 * bkz. GÖREV bölüm 1 (madde 45) - Numaratör Yönetimi'nin "Modül / Nesne"
 * seçimi. Yalnızca {@link #PRODUCT_STOCK_CODE} ve {@link #PRODUCT_BARCODE}
 * bu görevde gerçek üretim akışlarına (ProductController/`NumeratorService`)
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
    SUPPLIER_CODE
}
