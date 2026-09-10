package com.serp.domain.purchase;

/**
 * bkz. PROGRESS madde 157 - Satınalma Talebi (İç Talep) yaşam döngüsü. Mali verisiz; onay
 * tek adımlı (yönetici "Onayla / Reddet"). RFQ/teklif akışı KALDIRILDI.
 *
 * <pre>
 *   DRAFT               → PENDING_APPROVAL (Onaya Gönder) / (sil)
 *   PENDING_APPROVAL    → APPROVED (Onayla) / REJECTED (Reddet) / DRAFT (geri çek)
 *   APPROVED            → CONVERTED_TO_ORDER (tüm kalemler siparişe döndü) / APPROVED (kısmi)
 *   REJECTED            → (terminal - kopyalanabilir)
 *   CONVERTED_TO_ORDER  → APPROVED (bağlı siparişler iptal edilirse geri döner)
 * </pre>
 */
public enum PurchaseRequisitionStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    CONVERTED_TO_ORDER
}
