package com.serp.service;

import com.serp.domain.accounting.ProductAccountMapping;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.ProductAccountMappingRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link AccountMappingResolverService}
 * (Cari) İLE BİREBİR aynı iskelet: önce ÜRÜN-özel eşleştirmeye bakar, yoksa ÜRÜN KATEGORİSİ-özel
 * eşleştirmeye düşer, o da yoksa {@code null} döner (Cari'deki gibi "sessiz" - eşleştirme
 * tanımlamamış %99 ürün için varsayılan yoldur, çağıran {@link com.serp.engine.ProductAccountRouter}
 * bu durumda mevcut KDV-oranı formülüne/override'ına düşer). Kategori HİYERARŞİSİ yürünmez -
 * yalnızca ürünün doğrudan {@code categoryId}'si kontrol edilir.
 */
@Service
public class ProductAccountMappingResolverService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ProductAccountMappingResolverService.class);

    private final ProductAccountMappingRepository productAccountMappingRepository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public ProductAccountMappingResolverService(
            ProductAccountMappingRepository productAccountMappingRepository,
            ChartOfAccountRepository chartOfAccountRepository) {
        this.productAccountMappingRepository = productAccountMappingRepository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    /**
     * @param baseCode  "600"/"621"/"153" - hangi hesap ROLÜ için override aranıyor.
     * @return override tanımlı ve hesap planında geçerliyse hedef kod; yoksa/geçersizse {@code
     *         null} (çağıran KDV-oranı formülüne/override'ına düşer - burada FALLBACK YOK,
     *         "override var mı yok mu" bilgisinin kendisi çağıran için önemli).
     */
    public String resolveOverride(Long companyId, String baseCode, Long productId, Long categoryId) {
        String candidate = candidateFor(companyId, baseCode, productId, categoryId);
        if (candidate == null) {
            return null;
        }
        if (chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, candidate).isPresent()) {
            return candidate;
        }
        log.warn("Stok hesap eşleştirmesi '{}' (companyId={}, baseCode={}, productId={}, categoryId={}) "
                + "hesap planında yok - KDV oranı bazlı varsayılana düşülüyor. Stok Hesap Bağlantısı "
                + "ekranından tanımı düzeltin ya da hesap planına bu kodu ekleyin.",
                candidate, companyId, baseCode, productId, categoryId);
        return null;
    }

    private String candidateFor(Long companyId, String baseCode, Long productId, Long categoryId) {
        if (productId != null) {
            Optional<ProductAccountMapping> direct = productAccountMappingRepository
                    .findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
                            companyId, ProductAccountMappingDimensionType.URUN, productId, baseCode);
            if (direct.isPresent()) {
                return direct.get().getTargetAccountCode();
            }
        }
        if (categoryId == null) {
            return null;
        }
        return productAccountMappingRepository
                .findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
                        companyId, ProductAccountMappingDimensionType.URUN_KATEGORISI, categoryId, baseCode)
                .map(ProductAccountMapping::getTargetAccountCode)
                .orElse(null);
    }
}
