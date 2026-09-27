package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.BusinessRuleViolationException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** Rol şablonu oluşturma/silme: yeni şirketlere kopyalanan roller (bkz. platform Rol Şablonları sayfası). */
@SpringBootTest
@Transactional
class PlatformRoleTemplateCrudTest {

    @Autowired PlatformUserController controller;

    /** V165: company 1'in "admin" kullanıcısı (id=1) platform yöneticisidir. */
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
    void createAndDeleteRoleTemplate() {
        String code = "TEST_ROL_" + (System.nanoTime() % 1_000_000);
        var created = controller.createRoleTemplate(new PlatformUserController.CreateRoleTemplateRequest(code, "Test Rolü", "açıklama"));
        assertEquals(code, created.code());
        assertTrue(controller.roleTemplates().stream().anyMatch(t -> t.code().equals(code)));

        controller.deleteRoleTemplate(created.id());
        assertTrue(controller.roleTemplates().stream().noneMatch(t -> t.code().equals(code)));
    }

    @Test
    void duplicateCodeAndAdminDeleteAreRejected() {
        String code = "DUP_ROL_" + (System.nanoTime() % 1_000_000);
        controller.createRoleTemplate(new PlatformUserController.CreateRoleTemplateRequest(code, "İlk", null));
        assertThrows(BusinessRuleViolationException.class,
                () -> controller.createRoleTemplate(new PlatformUserController.CreateRoleTemplateRequest(code, "Tekrar", null)));

        Long adminId = controller.roleTemplates().stream().filter(t -> t.code().equals("ADMIN")).findFirst().orElseThrow().id();
        assertThrows(BusinessRuleViolationException.class, () -> controller.deleteRoleTemplate(adminId));
    }
}
