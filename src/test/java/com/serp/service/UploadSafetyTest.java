package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class UploadSafetyTest {

    @Test
    void allowsListedExtensionsCaseInsensitively() {
        assertThat(UploadSafety.checkedExtension("Sozlesme.PDF", 100)).isEqualTo(".pdf");
        assertThat(UploadSafety.checkedExtension("a.b.xlsx", 100)).isEqualTo(".xlsx");
    }

    @Test
    void rejectsDangerousOrOversizedFiles() {
        assertThatThrownBy(() -> UploadSafety.checkedExtension("x.html", 10)).hasMessageContaining("yüklenemez");
        assertThatThrownBy(() -> UploadSafety.checkedExtension("x.exe", 10)).hasMessageContaining("yüklenemez");
        assertThatThrownBy(() -> UploadSafety.checkedExtension("noext", 10)).hasMessageContaining("yüklenemez");
        assertThatThrownBy(() -> UploadSafety.checkedExtension("a.pdf", 11L * 1024 * 1024)).hasMessageContaining("10 MB");
        // yol parçalı ad: yalnızca son parçanın uzantısı geçerli, uzantıya yol sızmaz
        assertThat(UploadSafety.checkedExtension(".." + (char) 92 + ".." + (char) 92 + "evil.pdf", 10)).isEqualTo(".pdf");
    }
}
