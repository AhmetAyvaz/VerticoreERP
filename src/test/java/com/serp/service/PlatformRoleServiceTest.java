package com.serp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Platform ekip rolleri: oluşturma/düzenleme/silme; destek yetkisi role bağlı; süper yönetici silinemez. */
@SpringBootTest
@Transactional
class PlatformRoleServiceTest {

    @Autowired PlatformRoleService roleService;

    @Test
    void createUpdateDeleteRoleAndSupportFlag() {
        var created = roleService.createRole("OZEL_ROL", "Özel Rol", List.of("COMPANIES_VIEW"), false);
        assertFalse(created.canSupport());
        assertFalse(roleService.canSupport("OZEL_ROL"));

        var updated = roleService.updateRole("OZEL_ROL", "Özel Rol 2", List.of("COMPANIES_VIEW", "AUDIT_VIEW"), true);
        assertTrue(updated.canSupport());
        assertTrue(roleService.canSupport("OZEL_ROL"));

        roleService.deleteRole("OZEL_ROL");
        assertThrows(BusinessRuleViolationException.class, () -> roleService.role("OZEL_ROL"));
    }

    @Test
    void superAdminSeedExistsAndCannotBeDeleted() {
        var sa = roleService.role("SUPER_ADMIN");
        assertEquals(true, sa.canSupport());
        assertThrows(BusinessRuleViolationException.class, () -> roleService.deleteRole("SUPER_ADMIN"));
    }

    @Test
    void unknownRoleHasNoSupport() {
        assertFalse(roleService.canSupport(null));
        assertFalse(roleService.canSupport("YOK"));
    }
}
