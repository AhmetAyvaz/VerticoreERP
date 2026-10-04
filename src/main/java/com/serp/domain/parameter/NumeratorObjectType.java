package com.serp.domain.parameter;

/**
 * Numaratör Yönetimi'nin "Modül / Nesne" seçimi.
 *
 * <p>bkz. PROGRESS madde 115 (Numaratör Konsolidasyonu - Single Source of Truth):
 * {@link #SALES_INVOICE}, {@link #PURCHASE_INVOICE}, {@link #SALES_DELIVERY_NOTE},
 * {@link #PURCHASE_DELIVERY_NOTE}, {@link #JOURNAL_ENTRY}, {@link #CUSTOMER_CODE},
 * {@link #SUPPLIER_CODE} ARTIK gerçek üretim akışlarına bağlıdır ({@link
 * com.serp.service.DocumentNumberGenerator} üzerinden - numaratör tanımlı değilse eski
 * `*_NUMBERING_FORMAT`/`DocumentNumberingService` + atomik sequence fallback'ine graceful
 * düşer). Kontrol Paneli'ndeki karşılık gelen `*_NUMBERING_FORMAT`/`*_AUTO_CODE_FORMAT`
 * parametreleri V71 ile KALDIRILDI. {@link #PRODUCT_STOCK_CODE}/{@link #PRODUCT_BARCODE}/
 * {@link #WAREHOUSE_CODE}/{@link #SALES_RETURN}/{@link #PURCHASE_RETURN}/{@link #PAYMENT}
 * zaten önceki maddelerde bağlanmıştı - böylece TÜM türler gerçek akışa bağlıdır.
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
    /** bkz. PROGRESS madde 114 bölüm 1 - Tahsilat/Ödeme Fişi; `Payment.paymentNumber` +
     * `PaymentController`/`BalanceOffsetController` üzerinden gerçek üretime bağlı. */
    PAYMENT,
    /** bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) - dördü de `DocumentNumberGenerator`
     * üzerinden gerçek üretime bağlı (numaratör tanımlı değilse `DocumentNumberingService` +
     * atomik sequence fallback). V75 seed: TEK-/STEK-/SIP-/SAS-{YYYY}, yıllık sıfırlamalı. */
    SALES_OFFER,
    PURCHASE_OFFER,
    SALES_ORDER,
    PURCHASE_ORDER,
    /** bkz. PROGRESS madde 157 - Satınalma Talebi (İç Talep). Numaratör tanımlı değilse
     * {@link com.serp.service.DocumentNumberGenerator} önek fallback'ine düşer (STL-{YYYY}-{000000}). */
    PURCHASE_REQUISITION,
    /** bkz. PROGRESS madde 138 - Merkezi Stok Fişi (Voucher Engine). Numaratör tanımlı değilse
     * {@link com.serp.service.DocumentNumberGenerator} tür bazlı önek fallback'ine düşer
     * (FIRE-/KNS-/DAT-/DIT-/SAF-/SYF-{YYYY}-{000000}, tür başına atomik sequence). */
    STOCK_VOUCHER,
    /** bkz. PROGRESS madde 141 - WMS Mal Kabul/Sevkiyat fişleri. Numaratör tanımlı değilse
     * {@link com.serp.service.DocumentNumberGenerator} tür bazlı önek fallback'ine düşer
     * (MKB-/SVK-{YYYY}-{000000}, tür başına atomik sequence - STOCK_VOUCHER ile AYNI ilke). */
    WMS_INBOUND,
    WMS_OUTBOUND,
    /** Müşteri/Tedarikçi Grup No (ekranlarda görünen kimlik, Grup Adı'ndan ayrı) - `PartyGroupService.create()`'te üretilir. */
    CUSTOMER_GROUP_CODE,
    SUPPLIER_GROUP_CODE,
    /** Ürün Tipi Kodu (UT-0001) - `ProductTypeService.create()`'te üretilir; `products.product_type` bu koda bağlıdır, değişmez. */
    PRODUCT_TYPE_CODE,
    /** Birim Kodu (BR-0001) - `UnitService.create()`'te üretilir; Birim Kısaltması (`units.code`, ADET/KG) ürün bağlantı anahtarı olarak ayrı kalır. */
    UNIT_CODE,
    /** Q4 - önceden elle/ayrı sayaçla numaralanan belgeler; hepsi {@link com.serp.service.DocumentNumberGenerator} üzerinden üretilir. */
    PROFESSIONAL_RECEIPT,
    STOCK_COUNTING,
    POS_RECEIPT,
    EMPLOYEE,
    STOCK_SCRAP,
    STOCK_TRANSFER,
    INTERNAL_TRANSFER,
    COMMERCIAL_AGREEMENT,
    FIXED_ASSET,
    /** bkz. Faz S / S1f - vitrin/pazaryeri sipariş numarası serileri (kanal başına; Numaratör Yönetimi'nden değiştirilebilir). */
    CHANNEL_ORDER_B2B,
    CHANNEL_ORDER_B2C,
    CHANNEL_ORDER_MARKETPLACE
}
