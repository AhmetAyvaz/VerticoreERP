package com.serp.service;

/**
 * Dönüşümle (sipariş/irsaliye → fatura) oluşan taslak faturanın Fatura Senaryosu önerisi. Şirket ayarı DEĞİL, karşı taraftan
 * türetilir (satış faturası formundaki kuralla aynı): e-Fatura mükellefi olmayan cariye e-Arşiv, mükellefe ticari fatura.
 * Kullanıcı taslakta senaryoyu değiştirebilir.
 */
public final class InvoiceProfiles {
    private InvoiceProfiles() {}

    public static String forParty(Boolean efaturaUser) {
        return Boolean.TRUE.equals(efaturaUser) ? "TICARI_FATURA" : "EARSIV";
    }
}
