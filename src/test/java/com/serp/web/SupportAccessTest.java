package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.AuditLogRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.UserRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Destek girişi: yalnızca PLATFORM oturumundan, gerekçeyle; şirket izin vermezse kapanır; işlemler denetim izine yazılır. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SupportAccessTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired JwtService jwtService;
    @Autowired SystemParameterRepository systemParameterRepository;
    @Autowired AuditLogRepository auditLogRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    private User admin;

    @BeforeEach
    void setUp() {
        admin = userRepository.findByUsername("admin").orElseThrow();
    }

    private String platformToken() {
        return jwtService.generateToken(admin, null, null, UserRole.ADMIN, AuthenticatedPrincipal.PLATFORM);
    }

    private String startBody(String reason) {
        return "{\"companyId\":" + admin.getCompanyId() + ",\"reason\":\"" + reason + "\"}";
    }

    @Test
    void companySessionCannotStartSupport() throws Exception {
        String companyToken = jwtService.generateToken(admin, null);
        mockMvc.perform(post("/api/auth/support/start").header("Authorization", "Bearer " + companyToken)
                        .contentType("application/json").content(startBody("Fatura ekranı hata veriyor")))
                .andExpect(status().isForbidden());
    }

    @Test
    void reasonIsMandatory() throws Exception {
        mockMvc.perform(post("/api/auth/support/start").header("Authorization", "Bearer " + platformToken())
                        .contentType("application/json").content(startBody("kısa")))
                .andExpect(status().isConflict());
    }

    @Test
    void supportSessionWorksIsAuditedAndStopsWhenCompanyRefuses() throws Exception {
        String body = mockMvc.perform(post("/api/auth/support/start").header("Authorization", "Bearer " + platformToken())
                        .contentType("application/json").content(startBody("Müşteri fatura ekranında hata bildirdi")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.scope").value("SUPPORT"))
                .andReturn().getResponse().getContentAsString();
        String supportToken = mapper.readTree(body).get("token").asText();

        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + supportToken)).andExpect(status().isOk());
        // Destek oturumu platform uçlarına erişemez (şirket kapsamlı).
        mockMvc.perform(get("/api/platform/overview").header("Authorization", "Bearer " + supportToken)).andExpect(status().isForbidden());
        // Değiştirici bir istek denetim izine yazılır.
        mockMvc.perform(post("/api/auth/select-company").header("Authorization", "Bearer " + supportToken)
                        .contentType("application/json").content("{\"companyId\":" + admin.getCompanyId() + "}"))
                .andExpect(status().isOk());

        var events = auditLogRepository.findTop500ByCompanyIdOrderByCreatedAtDesc(admin.getCompanyId()).stream()
                .map(a -> a.getEventType()).toList();
        assertTrue(events.contains("SUPPORT_SESSION_STARTED"), events.toString());
        assertTrue(events.contains("SUPPORT_ACTION"), events.toString());

        // Şirket destek erişimini kapatınca açık destek oturumu da düşer.
        systemParameterRepository.findByCompanyIdAndParamKey(admin.getCompanyId(), "SYS_SUPPORT_ACCESS_ENABLED")
                .ifPresent(p -> p.setParamValue("false"));
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + supportToken)).andExpect(status().isUnauthorized());
    }
}
