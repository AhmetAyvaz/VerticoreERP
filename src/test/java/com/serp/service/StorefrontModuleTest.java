package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S2a - STOREFRONT modülü: isteğe bağlı (varsayılan kapalı), açılınca rol şablonları, izin kataloğu. */
@SpringBootTest
@Transactional
class StorefrontModuleTest {

    private static final Long COMPANY = 1L;

    @Autowired CompanyEntitlementService entitlements;
    @Autowired StorefrontRoleService roleService;
    @Autowired JdbcTemplate jdbc;

    @Test
    void storefront_isOffByDefault_andOtherModulesAreUnaffected() {
        jdbc.update("DELETE FROM company_module_entitlements WHERE company_id = ? AND module_key = 'STOREFRONT'", COMPANY);
        entitlements.setModules(COMPANY, Map.of("SALES", true), 1L, true); // önbelleği tazele

        assertThat(entitlements.isEnabled(COMPANY, "STOREFRONT")).isFalse();
        assertThat(entitlements.modules(COMPANY)).containsEntry("STOREFRONT", false).containsEntry("SALES", true);
        assertThat(CompanyEntitlementService.ALL_MODULES).contains("STOREFRONT");
    }

    @Test
    void enablingStorefront_turnsItOn_createsThreeRolesWithScopedPermissions_andDisablingTurnsItOff() {
        jdbc.update("DELETE FROM roles WHERE company_id = ? AND code LIKE 'VITRIN_%'", COMPANY);

        entitlements.setModules(COMPANY, Map.of("STOREFRONT", true), 1L, true);

        assertThat(entitlements.isEnabled(COMPANY, "STOREFRONT")).isTrue();
        assertThat(roleKeys("VITRIN_YONETICISI")).contains("STOREFRONT", "STOREFRONT.STOREFRONTS", "STOREFRONT.ORDERS.APPROVE",
                "STOREFRONT.PRODUCTS.CREATE", "STOREFRONT.CONTENT.DELETE");
        assertThat(roleKeys("VITRIN_SIPARIS_OPERATORU")).contains("STOREFRONT", "STOREFRONT.ORDERS", "STOREFRONT.ORDERS.APPROVE")
                .doesNotContain("STOREFRONT.PRODUCTS", "STOREFRONT.STOREFRONTS", "STOREFRONT.CONTENT");
        assertThat(roleKeys("VITRIN_ICERIK_EDITORU")).contains("STOREFRONT", "STOREFRONT.PRODUCTS.UPDATE", "STOREFRONT.CONTENT")
                .doesNotContain("STOREFRONT.ORDERS", "STOREFRONT.STOREFRONTS", "STOREFRONT.ORDERS.APPROVE");
        // hiçbir vitrin rolü diğer modüllerin iznini taşımaz
        for (String role : List.of("VITRIN_YONETICISI", "VITRIN_SIPARIS_OPERATORU", "VITRIN_ICERIK_EDITORU")) {
            assertThat(roleKeys(role)).allMatch(k -> k.equals("STOREFRONT") || k.startsWith("STOREFRONT."));
        }

        entitlements.setModules(COMPANY, Map.of("STOREFRONT", false), 1L, true);
        assertThat(entitlements.isEnabled(COMPANY, "STOREFRONT")).isFalse();
    }

    @Test
    void ensureRoles_isIdempotent_andKeepsCustomizations() {
        jdbc.update("DELETE FROM roles WHERE company_id = ? AND code LIKE 'VITRIN_%'", COMPANY);
        assertThat(roleService.ensureRoles(COMPANY)).isEqualTo(3);

        jdbc.update("DELETE FROM role_permissions WHERE role_id = (SELECT id FROM roles WHERE company_id = ? AND code = 'VITRIN_SIPARIS_OPERATORU') "
                + "AND permission_id = (SELECT id FROM permissions WHERE \"key\" = 'STOREFRONT.ORDERS.APPROVE')", COMPANY);
        assertThat(roleService.ensureRoles(COMPANY)).isZero();
        assertThat(roleKeys("VITRIN_SIPARIS_OPERATORU")).doesNotContain("STOREFRONT.ORDERS.APPROVE"); // kurumun ince ayarı korunur
    }

    private List<String> roleKeys(String roleCode) {
        return jdbc.queryForList("SELECT p.\"key\" FROM role_permissions rp JOIN roles r ON r.id = rp.role_id "
                + "JOIN permissions p ON p.id = rp.permission_id WHERE r.company_id = ? AND r.code = ?", String.class, COMPANY, roleCode);
    }
}
