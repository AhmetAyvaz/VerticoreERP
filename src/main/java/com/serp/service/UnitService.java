package com.serp.service;

import com.serp.domain.inventory.Unit;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductUnitRepository;
import com.serp.repository.UnitRepository;
import com.serp.web.dto.UnitDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar). Düz
 * (hiyerarşisiz) tanım listesi; desen olarak {@link ProductTypeService} ile AYNI iş kuralları:
 * {@code (company_id, code)} benzersiz, kullanımdaki (Ana Birim/İkincil Birim/Alternatif Birim
 * kodu olarak) veya {@code is_system} birim silinemez (yalnızca pasife alınır).
 */
@Service
public class UnitService {

    private final UnitRepository repository;
    private final ProductRepository productRepository;
    private final ProductUnitRepository productUnitRepository;
    private final DocumentNumberGenerator documentNumberGenerator;

    public UnitService(UnitRepository repository, ProductRepository productRepository,
            ProductUnitRepository productUnitRepository, DocumentNumberGenerator documentNumberGenerator) {
        this.documentNumberGenerator = documentNumberGenerator;
        this.repository = repository;
        this.productRepository = productRepository;
        this.productUnitRepository = productUnitRepository;
    }

    public List<UnitDto> list(Long companyId) {
        return repository.findByCompanyIdOrderBySortOrderAscNameAsc(companyId).stream()
                .map(u -> toDto(companyId, u)).toList();
    }

    /** Ürün formu dropdown'ları - yalnızca AKTIF birimler. */
    public List<UnitDto> listActive(Long companyId) {
        return repository.findByCompanyIdAndIsActiveTrueOrderBySortOrderAscNameAsc(companyId).stream()
                .map(u -> toDto(companyId, u)).toList();
    }

    @Transactional
    public UnitDto create(Long companyId, UnitDto request) {
        String name = requireName(request);
        String code = requireCode(request);
        if (repository.existsByCompanyIdAndCodeIgnoreCase(companyId, code)) {
            throw new BusinessRuleViolationException("Bu kod ile bir birim zaten mevcut: " + code);
        }
        Unit u = new Unit();
        u.setCompanyId(companyId);
        u.setUnitNo(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.UNIT_CODE, null, "BR", "UNIT_CODE"));
        u.setCode(code);
        u.setName(name);
        u.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        u.setIsActive(request.getIsActive() == null || request.getIsActive());
        u.setIsSystem(false);
        u.setCreatedAt(LocalDateTime.now());
        u.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(u));
    }

    @Transactional
    public UnitDto update(Long companyId, Long id, UnitDto request) {
        Unit u = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Birim bulunamadı: id=" + id));
        String name = requireName(request);
        // bkz. sınıf yorumu - çekirdek (is_system) birimlerin kodu, ürün kartlarındaki serbest-
        // metin alanlarla (products.unit/secondary_unit, product_units.unit_code) eşleştiğinden
        // ASLA değiştirilemez (ProductTypeService.update ile AYNI ilke).
        if (request.getCode() != null && !request.getCode().isBlank()) {
            String newCode = request.getCode().trim().toUpperCase();
            if (!newCode.equalsIgnoreCase(u.getCode())) {
                if (Boolean.TRUE.equals(u.getIsSystem())) {
                    throw new BusinessRuleViolationException("Çekirdek birimin kodu değiştirilemez: " + u.getCode());
                }
                if (isInUse(companyId, u.getCode())) {
                    throw new BusinessRuleViolationException(
                            "Bu birime bağlı ürünler olduğundan kod değiştirilemez (önce ürünlerin birimini değiştirin).");
                }
                if (repository.existsByCompanyIdAndCodeIgnoreCaseAndIdNot(companyId, newCode, id)) {
                    throw new BusinessRuleViolationException("Bu kod ile bir birim zaten mevcut: " + newCode);
                }
                u.setCode(newCode);
            }
        }
        u.setName(name);
        if (request.getSortOrder() != null) {
            u.setSortOrder(request.getSortOrder());
        }
        if (request.getIsActive() != null) {
            u.setIsActive(request.getIsActive());
        }
        u.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(u));
    }

    @Transactional
    public UnitDto setStatus(Long companyId, Long id, boolean active) {
        Unit u = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Birim bulunamadı: id=" + id));
        u.setIsActive(active);
        u.setUpdatedAt(LocalDateTime.now());
        return toDto(companyId, repository.save(u));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        Unit u = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Birim bulunamadı: id=" + id));
        if (Boolean.TRUE.equals(u.getIsSystem())) {
            throw new DeleteBlockedException(
                    "Çekirdek birim silinemez (" + u.getName() + ") - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        if (isInUse(companyId, u.getCode())) {
            throw new DeleteBlockedException(
                    "Bu birime bağlı ürünler bulunmaktadır. Silinemez - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        repository.delete(u);
    }

    private boolean isInUse(Long companyId, String code) {
        return productRepository.existsByCompanyIdAndUnitIgnoreCaseAndIsDeletedFalse(companyId, code)
                || productRepository.existsByCompanyIdAndSecondaryUnitIgnoreCaseAndIsDeletedFalse(companyId, code)
                || productUnitRepository.existsByCompanyIdAndUnitCodeIgnoreCase(companyId, code);
    }

    private UnitDto toDto(Long companyId, Unit u) {
        UnitDto dto = new UnitDto();
        dto.setId(u.getId());
        dto.setUnitNo(u.getUnitNo());
        dto.setCode(u.getCode());
        dto.setName(u.getName());
        dto.setSortOrder(u.getSortOrder());
        dto.setIsActive(u.getIsActive());
        dto.setIsSystem(u.getIsSystem());
        dto.setInUse(isInUse(companyId, u.getCode()));
        return dto;
    }

    private String requireName(UnitDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Birim Adı zorunludur");
        }
        return request.getName().trim();
    }

    private String requireCode(UnitDto request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new IllegalArgumentException("Kod zorunludur");
        }
        return request.getCode().trim().toUpperCase();
    }
}
