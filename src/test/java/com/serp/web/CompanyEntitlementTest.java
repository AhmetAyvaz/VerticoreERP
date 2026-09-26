package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.CompanyEntitlementService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Şirket paketi: kapalı modülün API'si 403 (MODULE_DISABLED) döner ve menüde kapalı görünür; sistem/kullanıcı modülü kapatılamaz. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CompanyEntitlementTest {

    @Autowired MockMvc mockMvc;
    @Autowired CompanyEntitlementService entitlementService;
    @Autowired com.serp.repository.UserRepository userRepository;

    /** Geliştirme veritabanında admin için 2FA açılmış olabilir; test parolayla girer (test işleminde geri alınır). */
    @org.junit.jupiter.api.BeforeEach
    void disableAdminTotp() {
        userRepository.findByUsername("admin").ifPresent(u -> {
            u.setTotpEnabled(false);
            userRepository.saveAndFlush(u);
        });
    }
    private final ObjectMapper mapper = new ObjectMapper();

    private String adminToken() throws Exception {
        String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                        .contentType("application/json").content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("token").asText();
    }

    @Test
    void disabledModuleIsForbiddenAndHiddenFromMenu() throws Exception {
        String token = adminToken();
        mockMvc.perform(get("/api/finance/payments").header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        entitlementService.setModules(1L, Map.of("FINANCE", false), null);

        mockMvc.perform(get("/api/finance/payments").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("MODULE_DISABLED"));
        String menu = mockMvc.perform(get("/api/config/menu").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        for (var item : mapper.readTree(menu)) {
            if ("FINANCE".equals(item.get("module").asText())) {
                assertEquals(false, item.get("enabled").asBoolean(), item.get("route").asText());
            }
        }
    }

    @Test
    void systemAndUsersModulesCannotBeClosed() {
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.setModules(1L, Map.of("SYSTEM", false), null));
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.setModules(1L, Map.of("USERS", false), null));
    }

    @Test
    void disabledScreenIsForbiddenAndLogged() throws Exception {
        String token = adminToken();
        mockMvc.perform(get("/api/finance/payments").header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        entitlementService.setScreens(1L, Map.of("FINANCE.TRANSACTIONS", false), null);

        mockMvc.perform(get("/api/finance/payments").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("SCREEN_DISABLED"));
        assertEquals("SCREEN", entitlementService.changeLog(1L, 5).get(0).kind());
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class,
                () -> entitlementService.setScreens(1L, Map.of("SYSTEM.CONTROL_PANEL", false), null));
    }

    @Test
    void applyPlanSetsModuleSetAndLogsChange() {
        entitlementService.applyPlan(1L, "TEMEL", null);
        assertEquals(false, entitlementService.modules(1L).get("HR"));
        assertEquals(true, entitlementService.modules(1L).get("SALES"));
        assertEquals("PLAN", entitlementService.changeLog(1L, 1).get(0).kind());
    }
}
