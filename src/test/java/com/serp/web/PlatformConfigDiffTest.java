package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** "Standarttan farklar": değer karşılaştırması biçim farklarını (büyük/küçük harf, boşluk, 1.0 / 1) yok sayar. */
class PlatformConfigDiffTest {

    @Test
    void sameValueIgnoresCaseWhitespaceAndNumericFormat() {
        assertThat(PlatformAdminController.sameValue("TRUE", "true")).isTrue();
        assertThat(PlatformAdminController.sameValue(" WARN_AND_ALLOW ", "WARN_AND_ALLOW")).isTrue();
        assertThat(PlatformAdminController.sameValue("1.50", "1.5")).isTrue();
        assertThat(PlatformAdminController.sameValue(null, "")).isTrue();
    }

    @Test
    void differentValuesAreDetected() {
        assertThat(PlatformAdminController.sameValue("BLOCK", "WARN_AND_ALLOW")).isFalse();
        assertThat(PlatformAdminController.sameValue("2", "1.5")).isFalse();
        assertThat(PlatformAdminController.sameValue("true", "false")).isFalse();
    }
}
