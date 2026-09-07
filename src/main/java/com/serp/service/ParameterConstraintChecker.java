package com.serp.service;

import com.serp.domain.parameter.catalog.ParameterCatalog;
import com.serp.domain.parameter.catalog.ParameterDefinition;
import com.serp.domain.parameter.catalog.ParameterRule;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * bkz. test.md FP-01 FAZ 3 - bir parametre değeri yazılırken/override edilirken katalogdaki
 * {@link ParameterRule} (REQUIRES / CONFLICTS) tutarlılık kurallarını uygular. İki yönü de
 * kontrol eder: (1) yazılan parametrenin kendi kuralları, (2) başka parametrelerin bu key'e
 * işaret eden kuralları (ör. {@code SALES_OPEN_DELIVERY_NOTE_ENABLED=false} yazımı,
 * {@code SALES_INV_STOCK_DEDUCT_MOMENT=ON_DELIVERY_NOTE} varken reddedilir).
 */
@Component
public class ParameterConstraintChecker {

    private final SystemParameterService systemParameterService;

    public ParameterConstraintChecker(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    /** {@code paramKey} = {@code proposedValue} yazımı katalog kurallarını ihlal ediyorsa fırlatır. */
    public void check(Long companyId, String paramKey, String proposedValue) {
        forwardRules(companyId, paramKey, proposedValue);
        reverseRules(companyId, paramKey, proposedValue);
    }

    /** Yazılan parametrenin kendi kuralları: sibling'lerin MEVCUT değerine bakılır. */
    private void forwardRules(Long companyId, String paramKey, String proposedValue) {
        ParameterDefinition def = ParameterCatalog.byKey(paramKey).orElse(null);
        if (def == null) {
            return;
        }
        for (ParameterRule rule : def.rules()) {
            if (!rule.appliesTo(proposedValue)) {
                continue;
            }
            evaluate(rule, currentValue(companyId, rule.otherKey()));
        }
    }

    /** Bu key'e işaret eden diğer parametrelerin kuralları: proposedValue "other" tarafı olur. */
    private void reverseRules(Long companyId, String paramKey, String proposedValue) {
        for (ParameterDefinition other : ParameterCatalog.ALL) {
            for (ParameterRule rule : other.rules()) {
                if (!rule.otherKey().equals(paramKey)) {
                    continue;
                }
                String triggerValue = currentValue(companyId, other.key());
                if (!rule.appliesTo(triggerValue)) {
                    continue;
                }
                evaluate(rule, proposedValue);
            }
        }
    }

    private void evaluate(ParameterRule rule, String otherActualValue) {
        boolean matches = Objects.equals(nz(otherActualValue), nz(rule.otherValue()));
        if (rule.kind() == ParameterRule.Kind.REQUIRES && !matches) {
            throw new BusinessRuleViolationException(rule.message());
        }
        if (rule.kind() == ParameterRule.Kind.CONFLICTS && matches) {
            throw new BusinessRuleViolationException(rule.message());
        }
    }

    private String currentValue(Long companyId, String key) {
        String catalogDefault = ParameterCatalog.byKey(key)
                .map(ParameterDefinition::defaultValue)
                .orElse("");
        return systemParameterService.getString(companyId, key, catalogDefault);
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
