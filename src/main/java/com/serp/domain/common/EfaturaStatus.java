package com.serp.domain.common;

/**
 * bkz. GÖREV bölüm 7 (madde 46) - E-Dönüşüm / E-Fatura Yönetimi'nin GİB
 * simülasyon durum makinesi. {@code Invoice}/{@code PurchaseInvoice}'un
 * mevcut {@link DocumentStatus} (DRAFT/APPROVED/CANCELLED - stok/muhasebe
 * hareketlerini yöneten "gerçek" onay durumu) alanından KASITLI OLARAK
 * AYRI, ORTOGONAL bir alandır - {@code efatura_status} sütunu daha önce de
 * vardı ama hiçbir akış tarafından kullanılmıyordu (denetimde bulundu, her
 * zaman NONE kalıyordu); bu görev onu gerçek bir yaşam döngüsüne bağlar:
 *
 * <pre>
 * NONE --[Onayla &amp; GİB'e Gönder]--&gt; PENDING --[GİB: Onaylandı]--&gt; CONFIRMED
 *                                    PENDING --[GİB: Reddedildi]--&gt; REJECTED
 * </pre>
 *
 * NONE: hiç GİB'e gönderilmemiş Taslak. PENDING: "Onay Bekliyor / GİB
 * Sırasında" - iş onayı (stok/cari/tahsilat) uygulanmış ama Yevmiye Fişi
 * HENÜZ kesilmemiştir (bkz. SalesInvoiceService/PurchaseInvoiceService).
 * CONFIRMED: GİB "Onaylandı" simülasyonu sonrası - Yevmiye Fişi kesilmiştir.
 * REJECTED: GİB "Reddedildi" simülasyonu sonrası - iş onayı ters kayıtla
 * geri alınmış, {@code DocumentStatus} DRAFT'a döndürülmüştür (bkz.
 * SalesInvoiceController/PurchaseInvoiceController'ın DRAFT-only Düzenle/Sil
 * guard'ı - REJECTED faturalar bu sayede otomatik olarak yeniden
 * düzenlenebilir hale gelir, ayrı bir guard eklemeye gerek kalmaz).
 */
public enum EfaturaStatus {
    NONE,
    PENDING,
    CONFIRMED,
    REJECTED
}
