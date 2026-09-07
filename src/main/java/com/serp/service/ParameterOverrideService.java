package com.serp.service;

import com.serp.domain.parameter.ParameterValue;
import com.serp.domain.parameter.ParameterValueValidator;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.domain.parameter.catalog.ParameterDefinition;
import com.serp.domain.parameter.catalog.ScopeType;
import com.serp.repository.ParameterValueRepository;
import com.serp.web.dto.CreateParameterOverrideRequest;
import com.serp.web.dto.ParameterOverrideDto;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md FP-01 FAZ 2 - {@code parameter_value} CRUD (geçmiş korunur: silme YOK, kapatma VAR).
 * Katalog {@code scopeLevels} + {@link ParameterValueValidator} ile doğrular.
 */
@Service
public class ParameterOverrideService {

    private final ParameterValueRepository repository;
    private final ParameterConstraintChecker constraintChecker;

    public ParameterOverrideService(ParameterValueRepository repository, ParameterConstraintChecker constraintChecker) {
        this.repository = repository;
        this.constraintChecker = constraintChecker;
    }

    public List<ParameterOverrideDto> listOpen(Long companyId, String key) {
        requireCatalog(key);
        return repository.findByCompanyIdAndParamKeyAndValidToIsNullOrderByScopeTypeAscScopeIdAsc(companyId, key)
                .stream().map(this::toDto).toList();
    }

    public List<ParameterOverrideDto> history(Long companyId, String key) {
        requireCatalog(key);
        return repository.findByCompanyIdAndParamKeyOrderByValidFromDescIdDesc(companyId, key)
                .stream().map(this::toDto).toList();
    }

    @Transactional
    public ParameterOverrideDto create(Long companyId, Long userId, String key, CreateParameterOverrideRequest req) {
        ParameterDefinition def = requireCatalog(key);
        ScopeType scopeType = parseScope(req.getScopeType());
        if (!def.scopeLevels().contains(scopeType)) {
            throw new IllegalArgumentException(key + " parametresi " + scopeType
                    + " kapsamında tanımlanamaz (izin verilen: " + def.scopeLevels() + ").");
        }
        if (scopeType.requiresScopeId() && req.getScopeId() == null) {
            throw new IllegalArgumentException(scopeType + " kapsamı bir hedef kimliği (scopeId) gerektirir.");
        }
        Long scopeId = scopeType.requiresScopeId() ? req.getScopeId() : null;

        String normalized = ParameterValueValidator.validateAndNormalize(def, req.getValue());
        // bkz. test.md FP-01 FAZ 3 - katalog REQUIRES/CONFLICTS kuralları (şirket kapsamında;
        // alt kapsam kurallari henuz katalogda tanimli degil).
        if (scopeType == ScopeType.COMPANY) {
            constraintChecker.check(companyId, key, normalized);
        }
        LocalDate validFrom = req.getValidFrom() != null ? req.getValidFrom() : LocalDate.now();
        if (req.getValidTo() != null && !req.getValidTo().isAfter(validFrom)) {
            throw new IllegalArgumentException("Bitiş tarihi başlangıçtan sonra olmalıdır.");
        }

        // Aynı kapsam için açık bir override varsa kapat (yeni versiyon başlangıcında).
        repository.findByCompanyIdAndParamKeyAndValidToIsNullOrderByScopeTypeAscScopeIdAsc(companyId, key).stream()
                .filter(v -> v.getScopeType() == scopeType && java.util.Objects.equals(v.getScopeId(), scopeId))
                .forEach(v -> {
                    v.setValidTo(validFrom);
                    v.setUpdatedBy(userId);
                    v.setUpdatedAt(LocalDateTime.now());
                    repository.save(v);
                });

        ParameterValue pv = new ParameterValue();
        pv.setCompanyId(companyId);
        pv.setParamKey(key);
        pv.setScopeType(scopeType);
        pv.setScopeId(scopeId);
        pv.setParamValue(normalized);
        pv.setValidFrom(validFrom);
        pv.setValidTo(req.getValidTo());
        pv.setNote(req.getNote());
        pv.setCreatedBy(userId);
        pv.setCreatedAt(LocalDateTime.now());
        return toDto(repository.saveAndFlush(pv));
    }

    @Transactional
    public ParameterOverrideDto edit(Long companyId, Long userId, Long id, String value, LocalDate validTo, String note, Long version) {
        ParameterValue pv = load(companyId, id);
        if (version != null && !version.equals(pv.getVersion())) {
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(ParameterValue.class, id);
        }
        ParameterDefinition def = requireCatalog(pv.getParamKey());
        if (value != null) {
            pv.setParamValue(ParameterValueValidator.validateAndNormalize(def, value));
        }
        if (validTo != null) {
            if (!validTo.isAfter(pv.getValidFrom())) {
                throw new IllegalArgumentException("Bitiş tarihi başlangıçtan sonra olmalıdır.");
            }
            pv.setValidTo(validTo);
        }
        if (note != null) {
            pv.setNote(note);
        }
        pv.setUpdatedBy(userId);
        pv.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.saveAndFlush(pv));
    }

    @Transactional
    public ParameterOverrideDto close(Long companyId, Long userId, Long id) {
        ParameterValue pv = load(companyId, id);
        pv.setValidTo(LocalDate.now());
        pv.setUpdatedBy(userId);
        pv.setUpdatedAt(LocalDateTime.now());
        return toDto(repository.saveAndFlush(pv));
    }

    private ParameterValue load(Long companyId, Long id) {
        return repository.findById(id)
                .filter(v -> companyId.equals(v.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("Override bulunamadı: id=" + id));
    }

    private ParameterDefinition requireCatalog(String key) {
        return ParameterCatalog.byKey(key)
                .orElseThrow(() -> new IllegalArgumentException("Bilinmeyen parametre: " + key));
    }

    private ScopeType parseScope(String raw) {
        try {
            return ScopeType.valueOf(raw == null ? "" : raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Geçersiz kapsam: " + raw);
        }
    }

    private ParameterOverrideDto toDto(ParameterValue v) {
        ParameterOverrideDto dto = new ParameterOverrideDto();
        dto.setId(v.getId());
        dto.setParamKey(v.getParamKey());
        dto.setScopeType(v.getScopeType().name());
        dto.setScopeId(v.getScopeId());
        dto.setParamValue(v.getParamValue());
        dto.setValidFrom(v.getValidFrom());
        dto.setValidTo(v.getValidTo());
        dto.setNote(v.getNote());
        dto.setCreatedBy(v.getCreatedBy());
        dto.setCreatedAt(v.getCreatedAt());
        dto.setVersion(v.getVersion());
        dto.setOpen(v.getValidTo() == null);
        return dto;
    }
}
