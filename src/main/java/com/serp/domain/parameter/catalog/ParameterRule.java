package com.serp.domain.parameter.catalog;

/**
 * bkz. test.md FP-01 FAZ 3 - iki parametre arasındaki DEĞER-DUYARLI tutarlılık kuralı.
 * {@link ParameterDefinition#rules()} bu kuralları taşır; {@code ParameterConstraintChecker}
 * bir parametre yazılırken/override edilirken çalıştırır.
 *
 * <ul>
 *   <li>{@link Kind#REQUIRES}: bu parametre {@code whenValue} değerine ayarlanırsa,
 *       {@code otherKey} parametresinin etkin değeri {@code otherValue} OLMALIDIR.</li>
 *   <li>{@link Kind#CONFLICTS}: bu parametre {@code whenValue} değerine ayarlanırsa,
 *       {@code otherKey} parametresinin etkin değeri {@code otherValue} OLMAMALIDIR.</li>
 * </ul>
 *
 * {@code whenValue == null} → kural bu parametrenin her değerinde geçerlidir.
 */
public record ParameterRule(Kind kind, String whenValue, String otherKey, String otherValue, String message) {

    public enum Kind { REQUIRES, CONFLICTS }

    public ParameterRule {
        if (otherKey == null || otherKey.isBlank()) {
            throw new IllegalArgumentException("ParameterRule.otherKey zorunlu");
        }
        if (otherValue == null) {
            throw new IllegalArgumentException(otherKey + ": ParameterRule.otherValue zorunlu");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException(otherKey + ": ParameterRule.message zorunlu");
        }
    }

    public boolean appliesTo(String proposedValue) {
        return whenValue == null || whenValue.equals(proposedValue);
    }
}
