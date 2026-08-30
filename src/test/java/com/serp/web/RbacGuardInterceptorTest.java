package com.serp.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.RoleModulePermission;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.RoleModulePermissionRepository;
import com.serp.repository.UserRepository;
import com.serp.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * role_module_permissions guard'inin (bkz. SS15 ek gorev 11) ve JWT tabanli
 * kimlik dogrulamanin (bkz. SS15 ek gorev 12) HTTP katmaninda gercekten
 * devreye girdigini dogrular: token yoksa 401, izin yoksa 403, ADMIN/izinli
 * roller icin gecer.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RbacGuardInterceptorTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RoleModulePermissionRepository roleModulePermissionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    private String tokenFor(String username, UserRole role) {
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername(username);
        user.setFullName("Test " + role);
        user.setRole(role);
        User saved = userRepository.save(user);
        return jwtService.generateToken(saved, null);
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/sales/customers")).andExpect(status().isUnauthorized());
    }

    @Test
    void kasiyerWithoutConfiguredPurchasePermissionIsForbidden() throws Exception {
        String token = tokenFor("rbac.kasiyer", UserRole.KASIYER);
        mockMvc.perform(get("/api/purchases/suppliers").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminAlwaysAllowedRegardlessOfConfiguredPermissions() throws Exception {
        String token = tokenFor("rbac.admin", UserRole.ADMIN);
        mockMvc.perform(get("/api/purchases/suppliers").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void roleWithExplicitViewPermissionIsAllowedButEditIsForbidden() throws Exception {
        RoleModulePermission permission = new RoleModulePermission();
        permission.setCompanyId(COMPANY_ID);
        permission.setRole(UserRole.SATIS_PERSONELI);
        permission.setModule(ErpModule.SALES);
        permission.setCanView(true);
        permission.setCanEdit(false);
        permission.setCanApprove(false);
        roleModulePermissionRepository.save(permission);

        String token = tokenFor("rbac.satispersoneli", UserRole.SATIS_PERSONELI);

        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/sales/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("{\"companyName\":\"Test\"}"))
                .andExpect(status().isForbidden());
    }
}
