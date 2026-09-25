package com.serp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CompanyRepository;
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

/** Platform paneli kullanıcı yönetimi, şirketsiz (yalnızca platform) hesap girişi ve şirket seçim ekranı. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PlatformUserManagementTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired CompanyRepository companyRepository;
    @Autowired JwtService jwtService;
    private final ObjectMapper mapper = new ObjectMapper();

    private User admin;

    @BeforeEach
    void setUp() {
        admin = userRepository.findByUsername("admin").orElseThrow();
        // Geliştirme veritabanında admin için 2FA açılmış olabilir; testler parola ile girer (değişiklik test işleminde geri alınır).
        admin.setTotpEnabled(false);
        userRepository.saveAndFlush(admin);
    }

    private String platformToken() {
        return jwtService.generateToken(admin, null, null, UserRole.ADMIN, AuthenticatedPrincipal.PLATFORM);
    }

    private String createBody(String username, String password, boolean platformOnly, Long companyId, String role) {
        return "{\"username\":\"" + username + "\",\"fullName\":\"Ayşe Yılmaz\",\"password\":\"" + password + "\",\"platformOnly\":" + platformOnly
                + (companyId == null ? "" : ",\"companyId\":" + companyId) + (role == null ? "" : ",\"role\":\"" + role + "\"") + "}";
    }

    @Test
    void platformAdminCreatesCompanylessAndCompanyUsers() throws Exception {
        String pt = platformToken();
        mockMvc.perform(post("/api/platform/users").header("Authorization", "Bearer " + pt).contentType("application/json")
                        .content(createBody("pl.yeni1", "Guclu!Parola2026", true, null, null)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.platformOnly").value(true))
                .andExpect(jsonPath("$.platformAdmin").value(true)).andExpect(jsonPath("$.memberships.length()").value(0));

        mockMvc.perform(post("/api/platform/users").header("Authorization", "Bearer " + pt).contentType("application/json")
                        .content(createBody("pl.yeni2", "Guclu!Parola2026", false, admin.getCompanyId(), "MUHASEBECI")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.platformOnly").value(false))
                .andExpect(jsonPath("$.memberships[0].role").value("MUHASEBECI"));

        // Aynı kullanıcı adı, şirketsiz ve platform dışı hesap ve zayıf parola reddedilir.
        mockMvc.perform(post("/api/platform/users").header("Authorization", "Bearer " + pt).contentType("application/json")
                        .content(createBody("pl.yeni1", "Guclu!Parola2026", true, null, null))).andExpect(status().isConflict());
        mockMvc.perform(post("/api/platform/users").header("Authorization", "Bearer " + pt).contentType("application/json")
                        .content(createBody("pl.yeni3", "Guclu!Parola2026", false, null, null))).andExpect(status().isConflict());
        mockMvc.perform(post("/api/platform/users").header("Authorization", "Bearer " + pt).contentType("application/json")
                        .content(createBody("pl.yeni4", "abc", true, null, null))).andExpect(status().isConflict());
    }

    @Test
    void membershipsCanBeAddedAndRemoved() throws Exception {
        String pt = platformToken();
        mockMvc.perform(post("/api/platform/users").header("Authorization", "Bearer " + pt).contentType("application/json")
                        .content(createBody("pl.uye1", "Guclu!Parola2026", false, admin.getCompanyId(), "MUHASEBECI"))).andExpect(status().isOk());
        Long id = userRepository.findByUsername("pl.uye1").orElseThrow().getId();
        Long second = companyRepository.findAll().stream().filter(c -> !c.getId().equals(admin.getCompanyId())).findFirst().orElseThrow().getId();

        mockMvc.perform(post("/api/platform/users/" + id + "/memberships").header("Authorization", "Bearer " + pt)
                        .contentType("application/json").content("{\"companyId\":" + second + ",\"role\":\"MANAGER\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.memberships.length()").value(2));
        mockMvc.perform(delete("/api/platform/users/" + id + "/memberships/" + second).header("Authorization", "Bearer " + pt))
                .andExpect(status().isOk());
    }

    @Test
    void companySessionCannotUsePlatformUserApi() throws Exception {
        String companyToken = jwtService.generateToken(admin, null);
        mockMvc.perform(get("/api/platform/users").header("Authorization", "Bearer " + companyToken)).andExpect(status().isForbidden());
    }

    @Test
    void companylessAccountWithoutTotpGetsSetupSessionOnly() throws Exception {
        admin.setPlatformOnly(true);
        userRepository.saveAndFlush(admin);
        var response = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}")).andReturn().getResponse();
        assertEquals(200, response.getStatus(), response.getContentAsString());
        JsonNode res = mapper.readTree(response.getContentAsString());
        assertEquals("SETUP", res.get("scope").asText());
        String token = res.get("token").asText();
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/platform/overview").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void webClientSeesCompanyChooserEvenWithSingleCompanyAndLogo() throws Exception {
        var response = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"username\":\"admin\",\"password\":\"admin123\",\"chooseCompany\":true}")).andReturn().getResponse();
        JsonNode res = mapper.readTree(response.getContentAsString());
        assertTrue(res.get("requiresCompanySelection").asBoolean());
        assertEquals(1, res.get("companies").size());
        assertTrue(res.get("companies").get(0).has("logoDataUri"));
    }
}
