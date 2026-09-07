package com.serp.service;

import com.serp.domain.parameter.ParameterValue;
import com.serp.domain.parameter.ScopeContext;
import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.repository.ParameterValueRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * bkz. test.md FP-01 / §14 FAZ 2 - kapsam-hiyerarşili + tarih-etkili parametre çözümlemesi.
 * {@code PricingEngine.scopeMatch} deseni: en yüksek {@code scopeType.precedence()} kazanır,
 * eşitlikte en yeni {@code valid_from}.
 *
 * <p>Çözümleme sırası:
 * <ol>
 *   <li>{@code parameter_value} - {@link ScopeContext} ile eşleşen, {@code atDate}'te etkili en spesifik dilim</li>
 *   <li>{@code system_parameters} (COMPANY düz değer) - {@link SystemParameterService}</li>
 *   <li>katalog varsayılanı</li>
 *   <li>çağıranın verdiği {@code argDefault}</li>
 * </ol>
 *
 * <p><b>Eski 5 {@code SystemParameterService} metodu bu yolu KULLANMAZ</b> (yalnız 2→4).
 */
@Service
public class ParameterResolver {

    private static final Logger log = LoggerFactory.getLogger(ParameterResolver.class);

    private final ParameterValueRepository parameterValueRepository;
    private final SystemParameterService systemParameterService;

    public ParameterResolver(ParameterValueRepository parameterValueRepository,
            SystemParameterService systemParameterService) {
        this.parameterValueRepository = parameterValueRepository;
        this.systemParameterService = systemParameterService;
    }

    public String resolveString(Long companyId, String key, ScopeContext scope, LocalDate atDate, String argDefault) {
        Optional<String> scoped = fromScopedValue(companyId, key, scope, atDate);
        if (scoped.isPresent()) {
            return scoped.get();
        }
        // system_parameters (COMPANY) - varsa; yoksa katalog varsayılanı; yoksa argDefault
        String companyValue = systemParameterService.getString(companyId, key, null);
        if (companyValue != null) {
            return companyValue;
        }
        return ParameterCatalog.byKey(key).map(d -> d.defaultValue())
                .filter(v -> v != null && !v.isEmpty())
                .orElse(argDefault);
    }

    public boolean resolveBoolean(Long companyId, String key, ScopeContext scope, LocalDate atDate, boolean argDefault) {
        String v = resolveString(companyId, key, scope, atDate, Boolean.toString(argDefault));
        return "true".equalsIgnoreCase(v);
    }

    public Integer resolveInteger(Long companyId, String key, ScopeContext scope, LocalDate atDate, Integer argDefault) {
        String v = resolveString(companyId, key, scope, atDate, argDefault == null ? null : argDefault.toString());
        if (v == null || v.isBlank()) {
            return argDefault;
        }
        try {
            return Integer.valueOf(v.trim());
        } catch (NumberFormatException e) {
            log.warn("Parametre {} tam sayı değil ('{}'), varsayılana dönülüyor", key, v);
            return argDefault;
        }
    }

    public BigDecimal resolveBigDecimal(Long companyId, String key, ScopeContext scope, LocalDate atDate, BigDecimal argDefault) {
        String v = resolveString(companyId, key, scope, atDate, argDefault == null ? null : argDefault.toPlainString());
        if (v == null || v.isBlank()) {
            return argDefault;
        }
        try {
            return new BigDecimal(v.trim());
        } catch (NumberFormatException e) {
            log.warn("Parametre {} ondalık değil ('{}'), varsayılana dönülüyor", key, v);
            return argDefault;
        }
    }

    /**
     * bkz. test.md FP-01 FAZ 2 - belirli bir kapsam+hedef için {@code atDate}'te etkili bir
     * {@code parameter_value} override'ı var mı? ({@code StockMovementService}'in legacy
     * {@code warehouses.allow_negative_stock} kolonuna düşmeden önce kontrolü için.)
     */
    public boolean hasScopedOverride(Long companyId, String key, com.serp.domain.parameter.catalog.ScopeType type,
            Long scopeId, LocalDate atDate) {
        return parameterValueRepository.findEffective(companyId, key, atDate).stream()
                .anyMatch(v -> v.getScopeType() == type && java.util.Objects.equals(v.getScopeId(), scopeId));
    }

    /**
     * bkz. test.md FP-01 FAZ 3 - YALNIZCA {@code parameter_value} kapsam/tarih dilimi (adım 1);
     * {@code system_parameters} / katalog / argDefault katmanlarına düşmez. Eski
     * {@code payroll_parameter_versions.effectiveValue} çağrılarının davranış-korumalı karşılığı:
     * çağıran kendi eski fallback zincirini {@code .orElseGet(...)} ile uygular.
     */
    public Optional<String> resolveScopedOnly(Long companyId, String key, ScopeContext scope, LocalDate atDate) {
        return fromScopedValue(companyId, key, scope, atDate);
    }

    private Optional<String> fromScopedValue(Long companyId, String key, ScopeContext scope, LocalDate atDate) {
        return parameterValueRepository.findEffective(companyId, key, atDate).stream()
                .filter(v -> matchesScope(v, scope))
                .max(Comparator
                        .comparingInt((ParameterValue v) -> v.getScopeType().precedence())
                        .thenComparing(ParameterValue::getValidFrom))
                .map(ParameterValue::getParamValue);
    }

    private boolean matchesScope(ParameterValue v, ScopeContext scope) {
        return switch (v.getScopeType()) {
            case COMPANY -> true; // her zaman geçerli
            case GLOBAL -> false; // parameter_value'da GLOBAL saklanmaz
            default -> {
                Long ctxId = scope.idFor(v.getScopeType());
                yield ctxId != null && ctxId.equals(v.getScopeId());
            }
        };
    }
}
