package com.serp.service;

import com.serp.domain.hr.PayrollItemDefinition;
import com.serp.domain.hr.PayrollItemType;
import com.serp.domain.hr.PayrollTaxTreatment;
import com.serp.repository.PayrollItemDefinitionRepository;
import com.serp.web.dto.hr.PayrollItemDefinitionDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 237 FAZ 3 - "Bordro Kalem Tanımları" (Kurulum) CRUD katmanı. Desen {@link
 * AccountMappingRuleService} İLE AYNI (list/create/update/setStatus/delete, {@link
 * BusinessRuleViolationException} doğrulama). Çözümleme (bir kalem tanımının bir bordro
 * satırında NASIL hesaplanacağı) burada DEĞİL, {@link PayrollService#recalculateLine}'da yapılır
 * - bu servis yalnızca admin ekranının tanım kayıtlarını yönetir.
 */
@Service
public class PayrollItemDefinitionService {

    private final PayrollItemDefinitionRepository repository;

    public PayrollItemDefinitionService(PayrollItemDefinitionRepository repository) {
        this.repository = repository;
    }

    public List<PayrollItemDefinitionDto> list(Long companyId) {
        return repository.findByCompanyIdOrderBySortOrderAscIdAsc(companyId).stream().map(this::toDto).toList();
    }

    public List<PayrollItemDefinitionDto> listActive(Long companyId) {
        return repository.findByCompanyIdAndIsActiveTrueOrderBySortOrderAscIdAsc(companyId).stream().map(this::toDto).toList();
    }

    @Transactional
    public PayrollItemDefinitionDto create(Long companyId, PayrollItemDefinitionDto request) {
        String code = requireCode(request);
        PayrollItemType itemType = requireItemType(request);
        if (repository.existsByCompanyIdAndCode(companyId, code)) {
            throw new BusinessRuleViolationException("Bu kod ile zaten bir bordro kalemi tanımlı: " + code);
        }
        PayrollItemDefinition d = new PayrollItemDefinition();
        d.setCompanyId(companyId);
        d.setCode(code);
        d.setName(requireName(request));
        d.setItemType(itemType);
        d.setTaxTreatment(itemType == PayrollItemType.EARNING
                ? (request.getTaxTreatment() == null ? PayrollTaxTreatment.TAXABLE : request.getTaxTreatment())
                : PayrollTaxTreatment.TAXABLE);
        d.setExemptDailyCapParamKey(requireCapKeyIfNeeded(d.getTaxTreatment(), request));
        d.setAccountCode(blankToNull(request.getAccountCode()));
        d.setIsActive(request.getIsActive() == null || request.getIsActive());
        d.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        d.setCreatedAt(LocalDateTime.now());
        d.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.save(d));
    }

    @Transactional
    public PayrollItemDefinitionDto update(Long companyId, Long id, PayrollItemDefinitionDto request) {
        PayrollItemDefinition d = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro kalemi bulunamadı: id=" + id));
        String code = requireCode(request);
        if (repository.existsByCompanyIdAndCodeAndIdNot(companyId, code, id)) {
            throw new BusinessRuleViolationException("Bu kod ile zaten bir bordro kalemi tanımlı: " + code);
        }
        PayrollItemType itemType = requireItemType(request);
        d.setCode(code);
        d.setName(requireName(request));
        d.setItemType(itemType);
        PayrollTaxTreatment treatment = itemType == PayrollItemType.EARNING
                ? (request.getTaxTreatment() == null ? PayrollTaxTreatment.TAXABLE : request.getTaxTreatment())
                : PayrollTaxTreatment.TAXABLE;
        d.setTaxTreatment(treatment);
        d.setExemptDailyCapParamKey(requireCapKeyIfNeeded(treatment, request));
        d.setAccountCode(blankToNull(request.getAccountCode()));
        if (request.getSortOrder() != null) {
            d.setSortOrder(request.getSortOrder());
        }
        if (request.getIsActive() != null) {
            d.setIsActive(request.getIsActive());
        }
        d.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.save(d));
    }

    @Transactional
    public PayrollItemDefinitionDto setStatus(Long companyId, Long id, boolean active) {
        PayrollItemDefinition d = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro kalemi bulunamadı: id=" + id));
        d.setIsActive(active);
        d.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.save(d));
    }

    @Transactional
    public void delete(Long companyId, Long id) {
        PayrollItemDefinition d = repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new IllegalArgumentException("Bordro kalemi bulunamadı: id=" + id));
        // bkz. sınıf yorumu - geçmiş dönemlerde bu tanıma bağlı payroll_line_items satırları
        // olabilir (FK RESTRICT); silme başarısız olursa kullanıcı Pasif yapmalı.
        repository.delete(d);
    }

    private PayrollItemDefinitionDto toDto(PayrollItemDefinition d) {
        PayrollItemDefinitionDto dto = new PayrollItemDefinitionDto();
        dto.setId(d.getId());
        dto.setCode(d.getCode());
        dto.setName(d.getName());
        dto.setItemType(d.getItemType());
        dto.setTaxTreatment(d.getTaxTreatment());
        dto.setExemptDailyCapParamKey(d.getExemptDailyCapParamKey());
        dto.setAccountCode(d.getAccountCode());
        dto.setIsActive(d.getIsActive());
        dto.setSortOrder(d.getSortOrder());
        return dto;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String requireCode(PayrollItemDefinitionDto request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new IllegalArgumentException("Kalem Kodu zorunludur");
        }
        return request.getCode().trim().toUpperCase();
    }

    private String requireName(PayrollItemDefinitionDto request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Kalem Adı zorunludur");
        }
        return request.getName().trim();
    }

    private PayrollItemType requireItemType(PayrollItemDefinitionDto request) {
        if (request.getItemType() == null) {
            throw new IllegalArgumentException("Kalem Tipi (Kazanç/Kesinti) zorunludur");
        }
        return request.getItemType();
    }

    private String requireCapKeyIfNeeded(PayrollTaxTreatment treatment, PayrollItemDefinitionDto request) {
        if (treatment != PayrollTaxTreatment.EXEMPT_WITH_DAILY_CAP) {
            return null;
        }
        if (request.getExemptDailyCapParamKey() == null || request.getExemptDailyCapParamKey().isBlank()) {
            throw new IllegalArgumentException("Günlük istisna tavanı için bir parametre anahtarı zorunludur (örn. HR_MEAL_EXEMPT_DAILY)");
        }
        return request.getExemptDailyCapParamKey().trim();
    }
}
