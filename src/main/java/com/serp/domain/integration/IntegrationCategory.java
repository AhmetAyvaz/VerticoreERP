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
    MARKETPLACE         // Pazaryeri (Trendyol, Hepsiburada)
}
