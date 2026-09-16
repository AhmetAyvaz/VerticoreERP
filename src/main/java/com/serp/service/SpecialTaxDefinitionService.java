package com.serp.service;

import com.serp.domain.accounting.SpecialTaxDefinition;
import com.serp.repository.ChartOfAccountRepository;
import com.serp.repository.SpecialTaxDefinitionRepository;
import com.serp.web.dto.SpecialTaxDefinitionDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" (Muhasebe > Tanımlamalar).
 * Düz (hiyerarşisiz) tanım listesi; desen {@link ProductTypeService} ile aynı - (company_id, code)
 * benzersiz, fiziksel silme yok (yalnızca is_active governance, ürün formundaki mevcut seçimler
 * geriye dönük bozulmasın diye - bkz. sınıf yorumu ProductFormPage.tsx snapshot/denormalize notu).
 */
@Service
public class SpecialTaxDefinitionService {

    private final SpecialTaxDefinitionRepository repository;
    private final ChartOfAccountRepository chartOfAccountRepository;

    public SpecialTaxDefinitionService(SpecialTaxDefinitionRepository repository, ChartOfAccountRepository chartOfAccountRepository) {
        this.repository = repository;
        this.chartOfAccountRepository = chartOfAccountRepository;
    }

    public List<SpecialTaxDefinitionDto> list(Long companyId) {
        return repository.findByCompanyIdOrderByNameAsc(companyId).stream().map(this::toDto).toList();
    }

    /** Ürün kartı dropdown'u - yalnızca AKTIF tanımlar. */
    public List<SpecialTaxDefinitionDto> listActive(Long companyId) {
        return repository.findByCompanyIdAndIsActiveTrueOrderByNameAsc(companyId).stream().map(this::toDto).toList();
    }

    @Transactional
    public SpecialTaxDefinitionDto create(Long companyId, SpecialTaxDefinitionDto request) {
        String name = requireName(request);
        String code = requireCode(request);
        if (repository.existsByCompanyIdAndCodeIgnoreCase(companyId, code)) {
            throw new BusinessRuleViolationException("Bu kod ile bir özel vergi tanımı zaten mevcut: " + code);
        }
        SpecialTaxDefinition t = new SpecialTaxDefinition();
        t.setCompanyId(companyId);
        t.setCode(code);
        t.setName(name);
        t.setGibListNo(trimToNull(request.getGibListNo()));
        t.setRatePercent(nz(request.getRatePercent()));
        t.setFixedAmount(nz(request.getFixedAmount()));
        t.setAccountCode(requireValidAccountCode(companyId, request));
        t.setIsActive(request.getIsActive() == null || request.getIsActive());
        t.setCreatedAt(LocalDateTime.now());
        t.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.save(t));
    }

    @Transactional
    public SpecialTaxDefinitionDto update(Long companyId, Long id, SpecialTaxDefinitionDto request) {
        SpecialTaxDefinition t = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Özel vergi tanımı bulunamadı: id=" + id));
        String name = requireName(request);
        String code = requireCode(request);
        if (!t.getCode().equalsIgnoreCase(code) && repository.existsByCompanyIdAndCodeIgnoreCaseAndIdNot(companyId, code, id)) {
            throw new BusinessRuleViolationException("Bu kod ile bir özel vergi tanımı zaten mevcut: " + code);
        }
        t.setCode(code);
        t.setName(name);
        t.setGibListNo(trimToNull(request.getGibListNo()));
        t.setRatePercent(nz(request.getRatePercent()));
        t.setFixedAmount(nz(request.getFixedAmount()));
        t.setAccountCode(requireValidAccountCode(companyId, request));
        if (request.getIsActive() != null) {
            t.setIsActive(request.getIsActive());
        }
        t.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.save(t));
    }

    @Transactional
    public SpecialTaxDefinitionDto setStatus(Long companyId, Long id, boolean active) {
        SpecialTaxDefinition t = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Özel vergi tanımı bulunamadı: id=" + id));
        t.setIsActive(active);
        t.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.save(t));
    }

    private SpecialTaxDefinitionDto toDto(SpecialTaxDefinition t) {
        SpecialTaxDefinitionDto dto = new SpecialTaxDefinitionDto();
        dto.setId(t.getId());
        dto.setCode(t.getCode());
        dto.setName(t.getName());
        dto.setGibListNo(t.getGibListNo());
        dto.setRatePercent(t.getRatePercent());
        dto.setFixedAmount(t.getFixedAmount());
        dto.setAccountCode(t.getAccountCode());
        dto.setIsActive(t.getIsActive());
        return dto;
    }

    /** bkz. "Hesap Eşleştirme Kuralları" - ÖTV/ÖİV Hesap Yönlendirmesi - OPSİYONEL (Cari'nin
     * aksine boş bırakılabilir), ama dolu girildiyse Faz 1'deki `requireTargetAccountCode` ile
     * AYNI desen: hesap planına karşı KAYIT ANINDA doğrulanır (admin'e anında hata, router'daki
     * sessiz fallback'e güvenilmez). */
    private String requireValidAccountCode(Long companyId, SpecialTaxDefinitionDto request) {
        String code = trimToNull(request.getAccountCode());
        if (code == null) {
            return null;
        }
        chartOfAccountRepository.findByCompanyIdAndAccountCode(companyId, code)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Muhasebe hesap kodu şirketin hesap planında bulunamadı: " + code));
        return code;
    }

    private String requireName(SpecialTaxDefinitionDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Vergi Adı zorunludur");
        }
        return request.getName().trim();
    }

    private String requireCode(SpecialTaxDefinitionDto request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new IllegalArgumentException("Kod zorunludur");
        }
        return request.getCode().trim().toUpperCase();
    }

    private String trimToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
