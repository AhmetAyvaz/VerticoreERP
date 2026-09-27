package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** Paket Oluşturucu'nun parametre seçici için sunduğu katalog: sırlar (SMTP_PASSWORD vb.) asla listelenmez. */
@SpringBootTest
@Transactional
class PlatformParameterCatalogTest {

    @Autowired PlatformAdminController controller;

    @BeforeEach
    void authAsPlatformAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, 1L, "admin", UserRole.ADMIN, 0L, AuthenticatedPrincipal.PLATFORM), "x", List.of()));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void catalogExcludesSecretsAndIncludesKnownParameter() {
        var rows = controller.parameterCatalog();
        assertTrue(rows.stream().anyMatch(r -> r.key().equals("SALES_INV_DEFAULT_DUE_DAYS")));
        assertFalse(rows.stream().anyMatch(r -> r.key().equals("SMTP_PASSWORD")));
    }
}
