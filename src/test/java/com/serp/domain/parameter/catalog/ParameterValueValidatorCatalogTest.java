package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.DECIMAL;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.parameter.ParameterValueValidator;
import org.junit.jupiter.api.Test;

/** bkz. test.md FP-01 - ParameterValueValidator'ın katalog (min/max/regex) overload'u. */
class ParameterValueValidatorCatalogTest {

    @Test
    void rejectsBelowMin() {
        var def = ParameterDefinition.of("X", ParameterModule.SYSTEM, INTEGER, "8").min("6").build();
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(def, "3"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("en az 6");
    }

    @Test
    void rejectsAboveMax() {
        var def = ParameterDefinition.of("X", ParameterModule.ACCOUNTING, DECIMAL, "20").range("0", "100").build();
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(def, "150"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("en fazla 100");
    }

    @Test
    void acceptsWithinRange() {
        var def = ParameterDefinition.of("X", ParameterModule.ACCOUNTING, DECIMAL, "20").range("0", "100").build();
        assertThat(ParameterValueValidator.validateAndNormalize(def, "42.5")).isEqualTo("42.5");
    }

    @Test
    void enforcesRegexForString() {
        var def = ParameterDefinition.of("X", ParameterModule.INVENTORY, STRING, "689.05")
                .regex(CatalogRegex.ACCOUNT_CODE).build();
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(def, "banana"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ParameterValueValidator.validateAndNormalize(def, "153.10")).isEqualTo("153.10");
    }

    @Test
    void emptyValueSkipsRangeAndRegex() {
        var def = ParameterDefinition.of("X", ParameterModule.SALES, INTEGER, "").min("1").build();
        assertThat(ParameterValueValidator.validateAndNormalize(def, "")).isEqualTo("");
    }
}
