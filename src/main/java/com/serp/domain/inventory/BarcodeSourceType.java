package com.serp.domain.inventory;

/** bkz. GÖREV bölüm 2 (madde 45) - ProductBarcode.sourceType. */
public enum BarcodeSourceType {
    /** Numaratör ile otomatik uretildi (bkz. NumeratorService, NumeratorObjectType.PRODUCT_BARCODE). */
    SYSTEM,
    /** Kullanici tarafindan elle girildi/eslestirildi (tedarikci/koli barkodu vb.). */
    MANUAL
}
