package com.serp.domain.integration;

/**
 * bkz. "Integration Hub" talimatı - entegrasyon kategorileri. Bugün yalnızca
 * {@link #E_TRANSFORMATION} gerçek downstream iş mantığına bağlıdır (e-Fatura/e-İrsaliye);
 * diğer kategoriler sağlayıcı-şeması + yapılandırma + health-check düzeyinde hazırdır,
 * {@code execute()} henüz bağlı değildir (dürüstçe {@code NOT_WIRED} döner).
 */
public enum IntegrationCategory {
    E_TRANSFORMATION,   // e-Fatura / e-İrsaliye entegratörü (Uyumsoft, Logo, Sovos, generic)
    PAYMENT_GATEWAY,    // Sanal POS / ödeme (Iyzico, PayTR, banka POS)
    BANK_STATEMENT,     // Açık Bankacılık / hesap hareketleri
    POS_DEVICE,         // ÖKC / yazarkasa POS
    MARKETPLACE,        // Pazaryeri (Trendyol, Hepsiburada)
    // bkz. kullanıcı talebi - e-Defter imza/GİB gönderim entegratörü (Uyumsoft vb.) AYRI kategori
    // (E_TRANSFORMATION'a KARIŞTIRILMADI: EInvoiceIntegratorClient.resolveActive tek-aktif-kayıt
    // varsayımıyla o kategoriyi okuyor - aynı kategoride ikinci bir aktif kayıt onu bozardı).
    // Eskiden system_parameters (EDEFTER_SIGN_*/EDEFTER_SUBMIT_*) + ayrı edefter_secrets
    // kasasındaydı - hem veri tekrarı hem de HİÇ arayüzü olmayan bir sır girişiydi; artık diğer
    // tüm dış servis bağlantılarıyla AYNI Entegrasyonlar ekranından yönetiliyor.
    EDEFTER,
    /** Kargo firması (MNG vb.): gönderi oluşturma, etiket, takip. Bkz. docs/VITRIN_TASARIM_BELGESI.md §6.2 */
    KARGO
}
