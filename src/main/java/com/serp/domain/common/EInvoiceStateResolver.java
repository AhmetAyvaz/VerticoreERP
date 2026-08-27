package com.serp.domain.common;

/**
 * bkz. kullanıcının E-Dönüşüm master promptu bölüm 3 - Fatura Statü &amp; Buton Haritası.
 * {@code Invoice}/{@code PurchaseInvoice}'un KASITLI OLARAK AYRI, ORTOGONAL iki alanını
 * ({@link DocumentStatus} - stok/muhasebe "iş onayı"; {@link EfaturaStatus} - GİB yaşam
 * döngüsü) TEK, kullanıcının istediği 7 değerli bir görünüme ("State Pattern") çeviren SALT
 * OKUNUR, türetilmiş bir fonksiyon - şemada YENİ bir sütun EKLEMEZ (iki alan da hâlâ ayrı ayrı
 * yazılır/okunur, bu yalnızca sunum/yetki katmanı için TEK bir görünüm üretir).
 */
public final class EInvoiceStateResolver {

    private EInvoiceStateResolver() {}

    public static String resolve(DocumentStatus status, EfaturaStatus efaturaStatus) {
        if (status == DocumentStatus.CANCELLED) {
            return "IPTAL_EDILDI";
        }
        if (status == DocumentStatus.DRAFT) {
            return "TASLAK";
        }
        if (status == DocumentStatus.PENDING_APPROVAL) {
            return "KAYDEDILDI";
        }
        // status == APPROVED: efaturaStatus ekseni belirler.
        if (efaturaStatus == null || efaturaStatus == EfaturaStatus.NONE) {
            return "ONAYLANDI";
        }
        return switch (efaturaStatus) {
            case PENDING -> "CEVAP_BEKLENIYOR";
            case CONFIRMED -> "GIB_ONAYLANDI";
            case REJECTED -> "GIB_REDDEDILDI";
            default -> "ONAYLANDI";
        };
    }

    /** bkz. GÖREV bölüm 3 - "Belge CEVAP_BEKLENIYOR veya GIB_ONAYLANDI statüsüne geçtiğinde...
     * kalem/tutar değişikliklerine kapatılmalıdır." Ayrı bir DB sütunu EKLENMEDİ (iki kaynaktan
     * türetilen bir bayrağı ayrıca PERSIST etmek senkron-dışı-kalma riski taşırdı) - salt-okunur
     * bir görüntüleme alanı; GERÇEK kilit zaten mevcut DRAFT-only Düzenle/Sil guard'ı ile
     * (SalesInvoiceController/PurchaseInvoiceController) uygulanır. */
    public static boolean isLocked(DocumentStatus status, EfaturaStatus efaturaStatus) {
        String state = resolve(status, efaturaStatus);
        return "CEVAP_BEKLENIYOR".equals(state) || "GIB_ONAYLANDI".equals(state);
    }
}
