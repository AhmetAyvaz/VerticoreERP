package com.serp.domain.common;

public enum DocumentStatus {
    DRAFT,
    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 11/12 - Taslak ile Onaylandı arasında YENİ, dahili bir onay adımı: "Onaya
     * Gönder" ile buraya geçilir (henüz HİÇBİR iş/stok/cari etkisi YOKTUR), "Onayla" mevcut
     * (değişmemiş) iş-onayı mantığını tetikleyip APPROVED'a taşır, "Reddet" (gerekçeyle) DRAFT'a
     * geri döner. */
    PENDING_APPROVAL,
    APPROVED,
    CANCELLED
}
