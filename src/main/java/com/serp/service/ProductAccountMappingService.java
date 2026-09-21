package com.serp.service;

import com.serp.domain.accounting.ChartOfAccount;
import com.serp.domain.accounting.ProductAccountMapping;
import com.serp.domain.accounting.ProductAccountMappingDimensionType;
import com.serp.domain.inventory.Category;
import com.serp.domain.inventory.Product;
import com.serp.repository.CategoryRepository;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.ProductAccountMappingRepository;
import com.serp.repository.ProductRepository;
import com.serp.web.dto.ProductAccountMappingDto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" - {@link
 * com.serp.service.AccountMappingRuleService} (Cari) İLE AYNI CRUD iskeleti. Çözümleme (bir
 * yevmiye kaydı sırasında hangi hesabın kullanılacağı) burada DEĞİL, {@link
 * ProductAccountMappingResolverService}'te yapılır.
 */
@Service
public class ProductAccountMappingService {

    /** bkz. "Tasarım Kararı" (PROGRESS madde 235) - yalnızca kullanıcının onayladığı kapsam:
     * Satış Geliri (600) / STMM Gider (621) / Stok (153). */
    private static final Set<String> VALID_BASE_CODES = Set.of("600", "621", "153");

    private final ProductAccountMappingRepository repository;
    private final ChartOfAccountRepository chartOfAccountRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    public ProductAccountMappingService(
            ProductAccountMappingRepository repository,
            ChartOfAccountRepository chartOfAccountRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository) {
        this.repository = repository;
        this.chartOfAccountRepository = chartOfAccountRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
    }

    public List<ProductAccountMappingDto> list(Long companyId) {
        return repository.findByCompanyIdOrderByIdDesc(companyId).stream()
                .map(r -> toDto(companyId, r)).toList();
    }

    @Transactional
    public ProductAccountMappingDto create(Long companyId, ProductAccountMappingDto request) {
        ProductAccountMappingDimensionType dimensionType = requireDimensionType(request);
        Long dimensionValueId = requireDimensionValueId(request);
        String baseCode = requireBaseCode(request);
        String targetAccountCode = requireTargetAccountCode(companyId, request);
        if (repository.existsByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
                companyId, dimensionType, dimensionValueId, baseCode)) {
            throw new BusinessRuleViolationException(
                    "Bu ürün/kategori ve hesap rolü için zaten bir eşleştirme tanımlı.");
        }
        ProductAccountMapping r = new ProductAccountMapping();
        r.setCompanyId(companyId);
        r.setDimensionType(dimensionType);
        r.setDimensionValueId(dimensionValueId);
        r.setBaseCode(baseCode);
        r.setTargetAccountCode(targetAccountCode);
        r.setIsActive(request.getIsActive() == null || request.getIsActive());
        r.setCreatedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(r));
    }

    @Transactional
    public ProductAccountMappingDto update(Long companyId, Long id, ProductAccountMappingDto request) {
        ProductAccountMapping r = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Stok hesap eşleştirmesi bulunamadı: id=" + id));
        String targetAccountCode = requireTargetAccountCode(companyId, request);
        r.setTargetAccountCode(targetAccountCode);
        if (request.getIsActive() != null) {
            r.setIsActive(request.getIsActive());
        }
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(r));
    }

    // ─────────────── Ürün kartı "Muhasebe Hesap Bağlantısı" (ürün formu vitrini) ───────────────

    /** Ürün formundaki 3 alanı (Stok 153 / Satış Geliri 600 / STMM 621) URUN boyutundaki bağlantı
     * satırlarına yazar - Cari formundaki "vitrin" deseniyle AYNI: form kaydedilince Stok Hesap Bağlantısı
     * listesinde satır kendiliğinden oluşur/güncellenir. {@code null} = alan gönderilmedi (mevcut korunur),
     * boş metin = bağlantı kaldırılır, dolu = hesap planında doğrulanıp yazılır. */
    @Transactional
    public void syncProductAccounts(Long companyId, Long productId, String stockAccount, String salesAccount, String cogsAccount) {
        upsertOrRemove(companyId, productId, "153", stockAccount);
        upsertOrRemove(companyId, productId, "600", salesAccount);
        upsertOrRemove(companyId, productId, "621", cogsAccount);
    }

    private void upsertOrRemove(Long companyId, Long productId, String baseCode, String accountCode) {
        if (accountCode == null) {
            return;
        }
        var existing = repository.findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCode(
                companyId, ProductAccountMappingDimensionType.URUN, productId, baseCode);
        if (accountCode.isBlank()) {
            existing.ifPresent(repository::delete);
            return;
        }
        ProductAccountMappingDto request = new ProductAccountMappingDto();
        request.setTargetAccountCode(accountCode);
        String code = requireTargetAccountCode(companyId, request);
        ProductAccountMapping r = existing.orElseGet(ProductAccountMapping::new);
        LocalDateTime now = LocalDateTime.now();
        if (r.getId() == null) {
            r.setCompanyId(companyId);
            r.setDimensionType(ProductAccountMappingDimensionType.URUN);
            r.setDimensionValueId(productId);
            r.setBaseCode(baseCode);
            r.setCreatedAt(now);
        }
        r.setTargetAccountCode(code);
        r.setIsActive(true);
        r.setUpdatedAt(now);
        repository.save(r);
    }

    /** Ürün kartına gösterilecek mevcut ürüne-özel (URUN boyutu, aktif) bağlantılar: baseCode → hesap kodu. */
    public java.util.Map<String, String> accountCodesForProduct(Long companyId, Long productId) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        for (String base : VALID_BASE_CODES) {
            repository.findByCompanyIdAndDimensionTypeAndDimensionValueIdAndBaseCodeAndIsActiveTrue(
                    companyId, ProductAccountMappingDimensionType.URUN, productId, base)
                    .ifPresent(m -> out.put(base, m.getTargetAccountCode()));
        }
        return out;
    }

    @Transactional
    public ProductAccountMappingDto setStatus(Long companyId, Long id, boolean active) {
        ProductAccountMapping r = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Stok hesap eşleştirmesi bulunamadı: id=" + id));
        r.setIsActive(active);
        r.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(r));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        ProductAccountMapping r = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Stok hesap eşleştirmesi bulunamadı: id=" + id));
        // bkz. AccountMappingRuleService.delete AYNI ilke - silmek ürünü/kategoriyi güvenle
        // KDV-oranı bazlı varsayılan hesaba geri döndürür, "kullanımda" silme engeli GEREKMİYOR.
        repository.delete(r);
    }

    private ProductAccountMappingDto toDto(Long companyId, ProductAccountMapping r) {
        ProductAccountMappingDto dto = new ProductAccountMappingDto();
        dto.setId(r.getId());
        dto.setDimensionType(r.getDimensionType());
        dto.setDimensionValueId(r.getDimensionValueId());
        dto.setDimensionValueLabel(dimensionValueLabelOf(companyId, r));
        dto.setBaseCode(r.getBaseCode());
        dto.setTargetAccountCode(r.getTargetAccountCode());
        dto.setTargetAccountName(chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, r.getTargetAccountCode())
                .map(ChartOfAccount::getAccountName).orElse(null));
        dto.setIsActive(r.getIsActive());
        return dto;
    }

    private String dimensionValueLabelOf(Long companyId, ProductAccountMapping r) {
        if (r.getDimensionType() == ProductAccountMappingDimensionType.URUN) {
            return productRepository.findByIdAndCompanyIdAndIsDeletedFalse(r.getDimensionValueId(), companyId)
                    .map(Product::getProductName).orElse("#" + r.getDimensionValueId());
        }
        return categoryRepository.findByIdAndCompanyIdAndIsDeletedFalse(r.getDimensionValueId(), companyId)
                .map(Category::getName).orElse("#" + r.getDimensionValueId());
    }

    private ProductAccountMappingDimensionType requireDimensionType(ProductAccountMappingDto request) {
        if (request.getDimensionType() == null) {
            throw new IllegalArgumentException("Boyut Tipi (Ürün/Ürün Kategorisi) zorunludur");
        }
        return request.getDimensionType();
    }

    private Long requireDimensionValueId(ProductAccountMappingDto request) {
        if (request.getDimensionValueId() == null) {
            throw new IllegalArgumentException("Ürün/Ürün Kategorisi seçimi zorunludur");
        }
        return request.getDimensionValueId();
    }

    private String requireBaseCode(ProductAccountMappingDto request) {
        if (request.getBaseCode() == null || !VALID_BASE_CODES.contains(request.getBaseCode().trim())) {
            throw new IllegalArgumentException("Hesap Rolü (600/621/153) zorunludur");
        }
        return request.getBaseCode().trim();
    }

    /** bkz. AccountMappingRuleService.requireTargetAccountCode AYNI ilke - hedef hesap kodu
     * KAYIT ANINDA hesap planına karşı doğrulanır. */
    private String requireTargetAccountCode(Long companyId, ProductAccountMappingDto request) {
        if (request.getTargetAccountCode() == null || request.getTargetAccountCode().isBlank()) {
            throw new IllegalArgumentException("Hedef Hesap Kodu zorunludur");
        }
        String code = request.getTargetAccountCode().trim();
        chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Hedef hesap kodu şirketin hesap planında bulunamadı: " + code));
        return code;
    }
}
