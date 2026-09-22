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

    /** bkz. KDV Oranı kararı (kullanıcı onayı) - {@link #resolve}'dan FARKLI: buradaki id yalnızca
     * "satır oluşturulduğunda hangi katalog satırı seçilmişti" izleme/raporlama amaçlıdır, ASLA
     * hesaplamanın kaynağı değildir. {@code numericValue} (fatura/ürün satırındaki gerçek sayısal
     * KDV oranı) HER ZAMAN olduğu gibi yazılır - bu metot yalnızca eşleşen katalog satırının id'sini
     * bulur (best-effort, eşleşme yoksa id boş kalır). İstekte yalnızca id gönderilmişse (numericValue
     * null) - ör. gelecekte id-only bir istemci - o durumda DA hesaplama kaynağı katalog satırının o
     * ANKİ code'u olur, ama bu yalnızca id-only istek için bir kolaylık, geçmiş kayıtları ASLA
     * etkilemez (yalnızca YENİ satır oluşturulurken çalışır). */
    public MasterDataItem resolveNumeric(Long companyId, String category, Long requestedId, java.math.BigDecimal numericValue) {
        if (requestedId != null) {
            return repository.findById(requestedId)
                    .filter(m -> companyId.equals(m.getCompanyId()) && category.equals(m.getCategory()))
                    .orElseThrow(() -> new IllegalArgumentException(
                            categoryLabel(category) + " bulunamadı: id=" + requestedId));
        }
        if (numericValue == null) {
            return null;
        }
        return repository.findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(companyId, category).stream()
                .filter(m -> numericEquals(m.getCode(), numericValue))
                .findFirst()
                .orElse(null);
    }

    /** {@link #resolveNumeric} sonucundan sayısal değeri türetir - yalnızca id-only istekte
     * (numericValue hiç gönderilmemişse) kullanılan geri düşüş; normal akışta hiç çağrılmaz
     * (istemci zaten sayısal değeri gönderir, bu metot onu EZMEZ). */
    public static java.math.BigDecimal numericValueOf(MasterDataItem item) {
        if (item == null || item.getCode() == null) {
            return null;
        }
        try {
            return new java.math.BigDecimal(item.getCode());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean numericEquals(String code, java.math.BigDecimal value) {
        if (code == null) {
            return false;
        }
        try {
            return new java.math.BigDecimal(code).compareTo(value) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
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
