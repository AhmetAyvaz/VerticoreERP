package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Yükleme politikası parametrik ama çalıştırılabilir/aktif içerik uzantıları hiçbir ayarla açılamaz. */
class UploadSafetyPolicyTest {

    @Test
    void customAllowListAndLimitApply() {
        assertThat(UploadSafety.checkedExtension("a.zip", 1024, 20, "pdf,zip")).isEqualTo(".zip");
        assertThatThrownBy(() -> UploadSafety.checkedExtension("a.pdf", 21L * 1024 * 1024, 20, "pdf"))
                .hasMessageContaining("20 MB");
    }

    @Test
    void dangerousExtensionsAreNeverAllowedEvenIfConfigured() {
        assertThatThrownBy(() -> UploadSafety.checkedExtension("a.html", 10, 10, "pdf,html,exe,svg"))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> UploadSafety.checkedExtension("a.exe", 10, 10, "exe"))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
