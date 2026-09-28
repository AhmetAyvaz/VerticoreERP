package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/** Sistem modülü şirket uygulamasından kalktı: rol/izin ağacında yalnızca destek oturumunda görünür. */
@SpringBootTest
@Transactional
class RoleSystemModuleHiddenTest {

    @Autowired RoleController controller;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(boolean support) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, 1L, "admin", UserRole.ADMIN, 0L, AuthenticatedPrincipal.COMPANY, support), "x", List.of()));
    }

    @Test
    void sirket_kullanicisi_rol_agacinda_sistem_izinlerini_gormez() {
        loginAs(false);
        assertThat(controller.listPermissions()).noneMatch(n -> "SYSTEM".equals(n.getKey()) || n.getKey().startsWith("SYSTEM."));
        assertThat(controller.listPermissions()).anyMatch(n -> n.getKey().startsWith("USERS"));
    }

    @Test
    void destek_oturumu_sistem_izinlerini_gorur() {
        loginAs(true);
        assertThat(controller.listPermissions()).anyMatch(n -> n.getKey().startsWith("SYSTEM"));
    }
}
