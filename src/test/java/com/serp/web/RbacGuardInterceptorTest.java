package com.serp.web;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.user.Role;
import com.serp.domain.user.RolePermission;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.domain.user.UserRoleAssignment;
import com.serp.repository.PermissionNodeRepository;
import com.serp.repository.RolePermissionRepository;
import com.serp.repository.RoleRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.UserRoleAssignmentRepository;
import com.serp.security.JwtService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tek izin ağacı + {@code ApiPermissionResolver} ile HTTP katmanındaki yetki kapısı (madde 242 adım 4 - test.md
 * SIS-02/SIS-03): token yoksa 401, izin yoksa 403, yönetici/izinli rol geçer; bir alt izin artık modülün tüm
 * API'sini açmaz, buton izinleri ayrı ayrı uygulanır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RbacGuardInterceptorTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired RolePermissionRepository rolePermissionRepository;
    @Autowired PermissionNodeRepository permissionNodeRepository;
    @Autowired UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Autowired JwtService jwtService;

    private final long seq = System.nanoTime() % 1_000_000;

    /** Yalnızca verilen izin anahtarlarına sahip özel rollü (STANDARD) bir kullanıcı için token. */
    private String tokenWithPermissions(String name, String... keys) {
        return tokenWithPermissions(false, name, keys);
    }

    private String tokenWithPermissions(boolean support, String name, String... keys) {
        Role role = new Role();
        role.setCompanyId(COMPANY_ID);
        role.setCode("RBAC_" + name.toUpperCase() + "_" + seq);
        role.setName("RBAC test " + name);
        role.setIsSystem(false);
        role.setCreatedAt(LocalDateTime.now());
        role = roleRepository.save(role);
        for (String key : keys) {
            RolePermission rp = new RolePermission();
            rp.setRoleId(role.getId());
            rp.setPermissionId(permissionNodeRepository.findByKey(key).orElseThrow(() -> new IllegalStateException(key)).getId());
            rolePermissionRepository.save(rp);
        }
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername("rbac." + name + "." + seq);
        user.setFullName("RBAC " + name);
        user.setRole(UserRole.STANDARD);
        user.setIsPlatformAdmin(support); // destek oturumu yalnızca platform yöneticisi için geçerli
        user = userRepository.save(user);
        UserRoleAssignment a = new UserRoleAssignment();
        a.setUserId(user.getId());
        a.setRoleId(role.getId());
        userRoleAssignmentRepository.save(a);
        return "Bearer " + (support ? jwtService.generateSupportToken(user, null, COMPANY_ID, 60) : jwtService.generateToken(user, null));
    }

    private String adminToken() {
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername("rbac.admin." + seq);
        user.setFullName("RBAC admin");
        user.setRole(UserRole.ADMIN);
        return "Bearer " + jwtService.generateToken(userRepository.save(user), null);
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/sales/customers")).andExpect(status().isUnauthorized());
    }

    @Test
    void userWithoutAnyPermission_isForbiddenFromDocuments_butCanReadReferenceData() throws Exception {
        String token = tokenWithPermissions("none");
        mockMvc.perform(get("/api/purchases/invoices").header("Authorization", token)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/accounting/journal-entries").header("Authorization", token))
                .andExpect(status().isForbidden());
        // Diğer ekranların seçim kutularında kullanılan referans veri okunabilir.
        mockMvc.perform(get("/api/purchases/suppliers").header("Authorization", token)).andExpect(status().isOk());
    }

    @Test
    void adminAlwaysAllowed() throws Exception {
        String token = adminToken();
        mockMvc.perform(get("/api/purchases/invoices").header("Authorization", token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/numerators").header("Authorization", token)).andExpect(status().isOk());
    }

    /** test.md SIS-03 kanıtı: yalnızca "Müşteri" izni olan kullanıcı eskiden tüm Satış belgelerini okuyup sipariş
     * oluşturabiliyordu. */
    @Test
    void customerPageOnly_doesNotOpenTheWholeSalesModule() throws Exception {
        String token = tokenWithPermissions("musteri", "SALES.CUSTOMERS");
        mockMvc.perform(get("/api/sales/invoices").header("Authorization", token)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/sales/orders").header("Authorization", token)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/sales/orders").header("Authorization", token)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        // Sayfa anahtarı yalnızca görüntüleme verir - müşteri eklemek için ayrı buton izni gerekir.
        mockMvc.perform(post("/api/sales/customers").header("Authorization", token)
                        .contentType("application/json").content("{\"companyName\":\"Test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void buttonPermission_grantsOnlyThatAction_plusViewingThePage() throws Exception {
        String token = tokenWithPermissions("onayci", "SALES.INVOICES.APPROVE");
        // Buton izni ekranı görüntülemeyi de kapsar.
        mockMvc.perform(get("/api/sales/invoices").header("Authorization", token)).andExpect(status().isOk());
        // Onay izni geçer (404/409 olabilir - yeter ki yetki kapısı geçsin).
        mockMvc.perform(post("/api/sales/invoices/999999999/approve").header("Authorization", token))
                .andExpect(status().is(not(403)));
        // Yeni fatura oluşturma ayrı izin.
        mockMvc.perform(post("/api/sales/invoices").header("Authorization", token)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/sales/invoices/999999999/cancel").header("Authorization", token))
                .andExpect(status().isForbidden());
    }

    @Test
    void moduleKey_grantsTheWholeModule() throws Exception {
        String token = tokenWithPermissions("satismodul", "SALES");
        mockMvc.perform(get("/api/sales/invoices").header("Authorization", token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/sales/orders").header("Authorization", token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/purchases/invoices").header("Authorization", token)).andExpect(status().isForbidden());
    }

    /** test.md SEC-02 - normal parametre düzenleme izni hassas parametreleri (şifre/sır/hesap kodu) açmaz. */
    @Test
    void controlPanelEdit_canEditNormalParam_butNotSensitiveOrSecurityParams() throws Exception {
        String token = tokenWithPermissions("sysedit", "SYSTEM.CONTROL_PANEL.EDIT");
        String support = tokenWithPermissions(true, "sysedit2", "SYSTEM.CONTROL_PANEL.EDIT");

        // Yazma yalnızca destek oturumunda açık; şirket kullanıcısı için hepsi 403 (bkz. systemSettings_areWritableOnlyInSupportSession).
        mockMvc.perform(put("/api/settings/parameters/SALES_INV_DEFAULT_DUE_DAYS").header("Authorization", support)
                        .contentType("application/json").content("{\"value\":\"30\"}"))
                .andExpect(status().is(not(403)));
        mockMvc.perform(put("/api/settings/parameters/SEC_MIN_PASSWORD_LENGTH").header("Authorization", token)
                        .contentType("application/json").content("{\"value\":\"8\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/settings/parameters/SMTP_PASSWORD").header("Authorization", token)
                        .contentType("application/json").content("{\"value\":\"x\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/settings/parameters/FX_REVAL_AR_ACCOUNT").header("Authorization", token)
                        .contentType("application/json").content("{\"value\":\"120.01\"}"))
                .andExpect(status().isForbidden());

        String sensitive = tokenWithPermissions(true, "hassas", "SYSTEM.SENSITIVE_PARAMETERS");
        mockMvc.perform(put("/api/settings/parameters/FX_REVAL_AR_ACCOUNT").header("Authorization", sensitive)
                        .contentType("application/json").content("{\"value\":\"120.01\"}"))
                .andExpect(status().is(not(403)));
    }

    /** Sistem ayarları yalnızca platform ekibinin destek oturumunda değiştirilir; şirket kullanıcısı izne sahip olsa da 403. */
    @Test
    void systemSettings_areWritableOnlyInSupportSession() throws Exception {
        String company = tokenWithPermissions("sysco", "SYSTEM.CONTROL_PANEL.EDIT");
        mockMvc.perform(put("/api/settings/parameters/SALES_INV_DEFAULT_DUE_DAYS").header("Authorization", company)
                        .contentType("application/json").content("{\"value\":\"30\"}"))
                .andExpect(status().isForbidden());
    }

    /** Destek oturumunda parola sıfırlama bağlantısı üretilemez; şirketin kendi kullanıcısı yapmalıdır. */
    @Test
    void supportSession_cannotResetPasswords() throws Exception {
        String support = tokenWithPermissions(true, "sup", "SYSTEM.CONTROL_PANEL.EDIT");
        mockMvc.perform(post("/api/users/1/reset-password-link").header("Authorization", support))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("SUPPORT_RESTRICTED"));
    }

    /** Eskiden rol ADI (ADMIN/MANAGER) ile korunan ekranlar artık izinle: numaratör yetkisi olan özel rol erişir. */
    @Test
    void formerlyAdminManagerOnlyScreens_followPermissions() throws Exception {
        String token = tokenWithPermissions("numarator", "SYSTEM.NUMERATORS");
        mockMvc.perform(get("/api/numerators").header("Authorization", token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/users").header("Authorization", token)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/customer-groups").header("Authorization", token)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
    }
}
