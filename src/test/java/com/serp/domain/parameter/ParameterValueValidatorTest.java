package com.serp.domain.parameter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** bkz. test.md FP-02 - parametre degeri tip/enum ile tutarli mi? */
class ParameterValueValidatorTest {

    @Test
    void enum_rejectsValueOutsideOptions() {
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(
                ParameterDataType.ENUM, "ALLOW,WARN_AND_ALLOW,BLOCK", "BANANA"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Geçersiz seçim");
    }

    @Test
    void enum_acceptsValidOptionAndTrims() {
        assertThat(ParameterValueValidator.validateAndNormalize(
                ParameterDataType.ENUM, "ALLOW,WARN_AND_ALLOW,BLOCK", "  BLOCK  "))
                .isEqualTo("BLOCK");
    }

    @Test
    void decimal_rejectsNonNumeric() {
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(
                ParameterDataType.DECIMAL, null, "not-a-number"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ONDALIK");
    }

    @Test
    void decimal_acceptsAndNormalizes() {
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.DECIMAL, null, " 7000.00 "))
                .isEqualTo("7000.00");
    }

    @Test
    void integer_rejectsDecimalAndText() {
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(ParameterDataType.INTEGER, null, "3.5"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(ParameterDataType.INTEGER, null, "abc"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void integer_acceptsPlainAndNegative() {
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.INTEGER, null, "42")).isEqualTo("42");
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.INTEGER, null, "-1")).isEqualTo("-1");
    }

    @Test
    void boolean_onlyTrueOrFalseCaseInsensitive() {
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.BOOLEAN, null, "TRUE")).isEqualTo("true");
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.BOOLEAN, null, "False")).isEqualTo("false");
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(ParameterDataType.BOOLEAN, null, "1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void string_passesThroughTrimmed() {
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.STRING, null, "  smtp.gmail.com  "))
                .isEqualTo("smtp.gmail.com");
    }

    @Test
    void enum_withoutOptions_rejectsBlankButAllowsValue() {
        assertThatThrownBy(() -> ParameterValueValidator.validateAndNormalize(ParameterDataType.ENUM, "", ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ParameterValueValidator.validateAndNormalize(ParameterDataType.ENUM, "", "SOMETHING"))
                .isEqualTo("SOMETHING");
    }
}
