package com.serp.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.service.integration.UrlSafety;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class UrlSafetyTest {

    @AfterEach
    void reset() {
        System.clearProperty("serp.env");
    }

    @Test
    void schemeIsAlwaysChecked_hostRulesOnlyInProduction() {
        assertThatThrownBy(() -> UrlSafety.assertAllowed("ftp://x.com")).hasMessageContaining("http");
        assertThatCode(() -> UrlSafety.assertAllowed("http://127.0.0.1:8080/x")).doesNotThrowAnyException();
        System.setProperty("serp.env", "prod");
        assertThatThrownBy(() -> UrlSafety.assertAllowed("https://127.0.0.1/x")).hasMessageContaining("iç ağa");
        assertThatThrownBy(() -> UrlSafety.assertAllowed("https://169.254.169.254/latest")).hasMessageContaining("iç ağa");
        assertThatThrownBy(() -> UrlSafety.assertAllowed("http://efatura.uyumsoft.com.tr")).hasMessageContaining("https");
    }
}
