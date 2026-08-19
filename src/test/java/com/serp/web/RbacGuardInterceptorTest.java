package com.serp.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.RoleModulePermission;
import com.serp.domain.user.UserRole;
import com.serp.repository.RoleModulePermissionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * role_module_permissions guard'inin (bkz. SS15 ek gorev 11) HTTP katmaninda
 * gercekten devreye girdigini dogrular: header yoksa serbest, izin yoksa 403,
 * izin varsa/ADMIN ise gecer.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RbacGuardInterceptorTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RoleModulePermissionRepository roleModulePermissionRepository;

    @Test
    void requestWithoutRoleHeaderPassesThrough() throws Exception {
        mockMvc.perform(get("/api/sales/customers").param("companyId", "1")).andExpect(status().isOk());
    }

    @Test
    void kasiyerWithoutConfiguredPurchasePermissionIsForbidden() throws Exception {
        mockMvc.perform(get("/api/purchases/suppliers").param("companyId", "1").header("X-User-Role", "KASIYER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminAlwaysAllowedRegardlessOfConfiguredPermissions() throws Exception {
        mockMvc.perform(get("/api/purchases/suppliers").param("companyId", "1").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk());
    }

    @Test
    void roleWithExplicitViewPermissionIsAllowed() throws Exception {
        RoleModulePermission permission = new RoleModulePermission();
        permission.setCompanyId(1L);
        permission.setRole(UserRole.SATIS_PERSONELI);
        permission.setModule(ErpModule.SALES);
        permission.setCanView(true);
        permission.setCanEdit(false);
        permission.setCanApprove(false);
        roleModulePermissionRepository.save(permission);

        mockMvc.perform(get("/api/sales/customers").param("companyId", "1").header("X-User-Role", "SATIS_PERSONELI"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/sales/customers")
                        .param("companyId", "1")
                        .header("X-User-Role", "SATIS_PERSONELI")
                        .contentType("application/json")
                        .content("{\"companyId\":1,\"companyName\":\"Test\"}"))
                .andExpect(status().isForbidden());
    }
}
