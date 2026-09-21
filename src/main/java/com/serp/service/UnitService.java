package com.serp.service;

import com.serp.domain.inventory.GibUnitCodes;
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
        GibUnitCodes.Entry gib = requireGibCode(request);
        assertGibCodeFree(companyId, gib.code(), null);
        String name = resolveName(request, gib);
        Unit u = new Unit();
        u.setCompanyId(companyId);
        u.setUnitNo(documentNumberGenerator.generate(
                companyId, NumeratorObjectType.UNIT_CODE, null, "BR", "UNIT_CODE"));
        // Teknik anahtar (units.code VARCHAR(20)): yeni birimlerde Birim Kodu; ekranda gösterilmez.
        if (u.getUnitNo().length() > 20) {
            throw new BusinessRuleViolationException(
                    "Birim Kodu 20 karakteri aşıyor (" + u.getUnitNo() + ") - Numaratör Yönetimi'nden 'Birim Kodu' önekini/hane sayısını kısaltın.");
        }
        u.setCode(u.getUnitNo());
        u.setName(name);
        u.setGibCode(gib.code());
        u.setSymbol(resolveSymbol(request, gib));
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
        // Teknik anahtar (code) ASLA değişmez; GİB kodu/ad/sembol düzenlenebilir.
        GibUnitCodes.Entry gib = requireGibCode(request);
        assertGibCodeFree(companyId, gib.code(), id);
        u.setName(resolveName(request, gib));
        u.setGibCode(gib.code());
        u.setSymbol(resolveSymbol(request, gib));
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
        if (isInUse(companyId, u)) {
            throw new DeleteBlockedException(
                    "Bu birime bağlı ürün veya belge kalemleri bulunmaktadır. Silinemez - bunun yerine Pasife Al kullanabilirsiniz.");
        }
        repository.delete(u);
    }

    private boolean isInUse(Long companyId, Unit u) {
        return repository.isReferenced(u.getId(), companyId, u.getCode())
                || productRepository.existsByCompanyIdAndUnitIgnoreCaseAndIsDeletedFalse(companyId, u.getCode())
                || productRepository.existsByCompanyIdAndSecondaryUnitIgnoreCaseAndIsDeletedFalse(companyId, u.getCode())
                || productUnitRepository.existsByCompanyIdAndUnitCodeIgnoreCase(companyId, u.getCode());
    }

    private UnitDto toDto(Long companyId, Unit u) {
        UnitDto dto = new UnitDto();
        dto.setId(u.getId());
        dto.setUnitNo(u.getUnitNo());
        dto.setCode(u.getCode());
        dto.setName(u.getName());
        dto.setGibCode(u.getGibCode());
        dto.setSymbol(u.getSymbol());
        dto.setSortOrder(u.getSortOrder());
        dto.setIsActive(u.getIsActive());
        dto.setIsSystem(u.getIsSystem());
        dto.setInUse(isInUse(companyId, u));
        return dto;
    }

    /** e-Fatura/e-İrsaliye XML'i için: ürün biriminin ({@code products.unit} = teknik anahtar) GİB Birim
     * Kodu. Katalogda bulunamazsa/GİB kodu boşsa {@code null} (çağıran eski yazı eşlemesine düşer). */
    public String resolveGibCode(Long companyId, String unitCode) {
        if (unitCode == null || unitCode.isBlank()) {
            return null;
        }
        return repository.findByCompanyIdAndCodeIgnoreCase(companyId, unitCode.trim())
                .map(Unit::getGibCode).orElse(null);
    }

    /** UBL satırındaki birim değeri: birimin GİB kodu; GİB kodu yoksa (eski/atanmamış birim) ürün
     * birim yazısı olduğu gibi döner ve {@code UblXmlBuilder.unitCode} eski yazı eşlemesine düşer. */
    public String eInvoiceUnit(Long companyId, String productUnit) {
        String gib = resolveGibCode(companyId, productUnit);
        return gib != null ? gib : productUnit;
    }

    private GibUnitCodes.Entry requireGibCode(UnitDto request) {
        GibUnitCodes.Entry gib = GibUnitCodes.get(request.getGibCode());
        if (gib == null) {
            throw new IllegalArgumentException("GİB Birim Kodu zorunludur ve listeden seçilmelidir");
        }
        return gib;
    }

    private void assertGibCodeFree(Long companyId, String gibCode, Long selfId) {
        boolean taken = selfId == null
                ? repository.existsByCompanyIdAndGibCode(companyId, gibCode)
                : repository.existsByCompanyIdAndGibCodeAndIdNot(companyId, gibCode, selfId);
        if (taken) {
            throw new BusinessRuleViolationException("Bu GİB Birim Kodu (" + gibCode + ") ile bir birim zaten tanımlı");
        }
    }

    /** Ad boşsa GİB kodunun Türkçe karşılığı; kullanıcı serbestçe yazdıysa o korunur. */
    private String resolveName(UnitDto request, GibUnitCodes.Entry gib) {
        return request.getName() == null || request.getName().isBlank() ? gib.name() : request.getName().trim();
    }

    private String resolveSymbol(UnitDto request, GibUnitCodes.Entry gib) {
        return request.getSymbol() == null || request.getSymbol().isBlank() ? gib.symbol() : request.getSymbol().trim();
    }
}
