package com.serp.service;

import com.serp.domain.inventory.ProductType;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductTypeRepository;
import com.serp.web.dto.ProductTypeDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" (dinamik tanım modülü). Düz (hiyerarşisiz)
 * bir tanım listesi; desen olarak {@link com.serp.service.PartyGroupService} / {@link CategoryService}
 * ile aynı iş kuralları: {@code (company_id, code)} + {@code (company_id, name)} benzersiz,
 * kullanımdaki veya {@code is_system} tip silinemez (yalnızca pasife alınır).
 */
@Service
public class ProductTypeService {

    private final ProductTypeRepository repository;
    private final ProductRepository productRepository;
    private final DocumentNumberGenerator documentNumberGenerator;

    public ProductTypeService(
            ProductTypeRepository repository,
            ProductRepository productRepository,
            DocumentNumberGenerator documentNumberGenerator) {
        this.repository = repository;
        this.productRepository = productRepository;
        this.documentNumberGenerator = documentNumberGenerator;
    }

    /** Tanım ekranı - aktif + pasif hepsi. */
    public List<ProductTypeDto> list(Long companyId) {
        return repository.findByCompanyIdAndIsDeletedFalseOrderBySortOrderAscNameAsc(companyId).stream()
                .map(t -> toDto(companyId, t))
                .toList();
    }

    /** Ürün kartı dropdown'u - yalnızca AKTIF tipler. */
    public List<ProductTypeDto> listActive(Long companyId) {
        return repository.findByCompanyIdAndStatusTrueAndIsDeletedFalseOrderBySortOrderAscNameAsc(companyId).stream()
                .map(t -> toDto(companyId, t))
                .toList();
    }

    @Transactional
    public ProductTypeDto create(Long companyId, ProductTypeDto request) {
        String name = requireName(request);
        // Ürün Tipi Kodu otomatik üretilir (Numaratör Yönetimi > PRODUCT_TYPE_CODE); istekteki kod yok sayılır.
        String code = generateCode(companyId);
        if (repository.existsByCompanyIdAndNameIgnoreCaseAndIsDeletedFalse(companyId, name)) {
            throw new BusinessRuleViolationException("Bu isimde bir ürün tipi zaten mevcut: " + name);
        }
        ProductType t = new ProductType();
        t.setCompanyId(companyId);
        t.setCode(code);
        t.setName(name);
        t.setDescription(trimToNull(request.getDescription()));
        t.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        t.setStatus(request.getStatus() == null || request.getStatus());
        t.setIsSystem(false);
        t.setIsService(Boolean.TRUE.equals(request.getIsService()));
        t.setCreatedAt(LocalDateTime.now());
        t.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(t));
    }

    @Transactional
    public ProductTypeDto update(Long companyId, Long id, ProductTypeDto request) {
        ProductType t = repository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Ürün tipi bulunamadı: id=" + id));
        String name = requireName(request);
        if (!t.getName().equalsIgnoreCase(name)
                && repository.existsByCompanyIdAndNameIgnoreCaseAndIsDeletedFalse(companyId, name)) {
            throw new BusinessRuleViolationException("Bu isimde bir ürün tipi zaten mevcut: " + name);
        }
        // `code` ürün kartlarındaki `products.product_type` ile eşleştiğinden ve otomatik üretildiğinden
        // DEĞİŞTİRİLEMEZ; istekteki kod yok sayılır.
        t.setName(name);
        t.setDescription(trimToNull(request.getDescription()));
        if (request.getSortOrder() != null) {
            t.setSortOrder(request.getSortOrder());
        }
        if (request.getStatus() != null) {
            t.setStatus(request.getStatus());
        }
        if (request.getIsService() != null) {
            t.setIsService(request.getIsService());
        }
        t.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(t));
    }

    @Transactional
    public ProductTypeDto setStatus(Long companyId, Long id, boolean status) {
        ProductType t = repository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Ürün tipi bulunamadı: id=" + id));
        t.setStatus(status);
        t.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(t));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        ProductType t = repository
                .findByIdAndCompanyIdAndIsDeletedFalse(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Ürün tipi bulunamadı: id=" + id));
        if (Boolean.TRUE.equals(t.getIsSystem())) {
            throw new DeleteBlockedException(
                    "Çekirdek ürün tipi silinemez (" + t.getName() + ") - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        if (productRepository.existsByCompanyIdAndProductTypeAndIsDeletedFalse(companyId, t.getCode())) {
            throw new DeleteBlockedException(
                    "Bu ürün tipine bağlı ürünler bulunmaktadır. Silinemez - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        t.setIsDeleted(true);
        t.setUpdatedAt(LocalDateTime.now());
        repository.save(t);
    }

    private ProductTypeDto toDto(Long companyId, ProductType t) {
        ProductTypeDto dto = new ProductTypeDto();
        dto.setId(t.getId());
        dto.setCode(t.getCode());
        dto.setName(t.getName());
        dto.setDescription(t.getDescription());
        dto.setSortOrder(t.getSortOrder());
        dto.setStatus(t.getStatus());
        dto.setIsSystem(t.getIsSystem());
        dto.setIsService(t.getIsService());
        dto.setInUse(productRepository.existsByCompanyIdAndProductTypeAndIsDeletedFalse(companyId, t.getCode()));
        return dto;
    }

    private String requireName(ProductTypeDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Ürün Tip Adı zorunludur");
        }
        return request.getName().trim();
    }

    /** Numaratörden bir sonraki Ürün Tipi Kodu; eski (elle girilmiş) bir kodla çakışırsa bir sonrakine geçer. */
    private String generateCode(Long companyId) {
        for (int i = 0; i < 20; i++) {
            String code = documentNumberGenerator.generate(
                    companyId, NumeratorObjectType.PRODUCT_TYPE_CODE, null, "UT", "PRODUCT_TYPE_CODE");
            if (!repository.existsByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(companyId, code)) {
                return code;
            }
        }
        throw new BusinessRuleViolationException("Benzersiz bir Ürün Tipi Kodu üretilemedi.");
    }

    private String trimToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
