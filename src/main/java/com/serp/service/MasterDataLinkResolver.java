package com.serp.service;

import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.MasterDataItemRepository;
import org.springframework.stereotype.Service;

/**
 * Muhasebe Hesap Tanımları araştırması (docs/muhasebe-hesap-tanimlari-tasarim.md) - {@code
 * master_data_items}'a bağlı alanların (Vergi Dairesi, Ödeme Yöntemi, Fatura Tipi...) artık düz
 * metin/kod yerine gerçek veritabanı id'siyle bağlanmasının TEK, paylaşılan çözümleyicisi - Birim
 * Tanımlama'daki {@code ProductController#normalizeUnits}/{@code unitIdOf} ile AYNI ilke, genel
 * hale getirildi (Customer/Supplier/Payment/Invoice/PurchaseInvoice'un HER BİRİNDE tekrarlanmasın
 * diye). Metin/kod kolonu (ör. {@code customers.tax_office}) KALIR - değişmeyen, ekranların ve
 * e-Fatura XML'inin okuduğu teknik anahtar; bu sınıf her yazımda id ile birlikte eşler.
 */
@Service
public class MasterDataLinkResolver {

    private final MasterDataItemRepository repository;

    public MasterDataLinkResolver(MasterDataItemRepository repository) {
        this.repository = repository;
    }

    /** İstekte {@code id} gönderilmişse onu (şirket + kategori doğrulayarak) döner; yoksa mevcut
     * metin/kod değerinden ({@code code} varsa önce onunla, yoksa {@code name} ile) en iyi çaba
     * (best-effort) eşleştirir - eşleşme yoksa {@code null} (eski/serbest metin veri bozulmaz,
     * yalnızca id bağlantısı eksik kalır). */
    public MasterDataItem resolve(Long companyId, String category, Long requestedId, String legacyText) {
        if (requestedId != null) {
            MasterDataItem item = repository.findById(requestedId)
                    .filter(m -> companyId.equals(m.getCompanyId()) && category.equals(m.getCategory()))
                    .orElseThrow(() -> new IllegalArgumentException(
                            categoryLabel(category) + " bulunamadı: id=" + requestedId));
            return item;
        }
        if (legacyText == null || legacyText.isBlank()) {
            return null;
        }
        String text = legacyText.trim();
        return repository.findFirstByCompanyIdAndCategoryAndCodeIgnoreCase(companyId, category, text)
                .or(() -> repository.findFirstByCompanyIdAndCategoryAndNameIgnoreCase(companyId, category, text))
                .orElse(null);
    }

    /** {@link #resolve} sonucundan yazılacak teknik metin/kod değerini türetir (code varsa code,
     * yoksa name - Vergi Dairesi'nde code her zaman boş olduğundan name kullanılır). */
    public static String textOf(MasterDataItem item) {
        if (item == null) {
            return null;
        }
        return item.getCode() != null && !item.getCode().isBlank() ? item.getCode() : item.getName();
    }

    private static String categoryLabel(String category) {
        return switch (category) {
            case "TAX_OFFICE" -> "Vergi Dairesi";
            case "PAYMENT_TYPE" -> "Ödeme Yöntemi";
            case "INVOICE_TYPE" -> "Fatura Tipi";
            case "CURRENCY" -> "Para Birimi";
            case "VAT_RATE" -> "KDV Oranı";
            default -> category;
        };
    }
}
