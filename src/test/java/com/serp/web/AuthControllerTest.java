package com.serp.web;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.web.dto.LoginRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * V4__seed_admin_user.sql ile eklenen demo ADMIN kullanicisi (admin/admin123)
 * uzerinden gercek giris akisini dogrular (bkz. SS15 ek gorev 12).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.serp.repository.UserRepository userRepository;

    /** Geliştirme veritabanında admin için 2FA açılmış olabilir; bu testler parolayla girer (değişiklik test işleminde geri alınır). */
    @org.junit.jupiter.api.BeforeEach
    void disableAdminTotp() {
        userRepository.findByUsername("admin").ifPresent(u -> {
            u.setTotpEnabled(false);
            userRepository.saveAndFlush(u);
        });
    }

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void loginWithSeededAdminCredentialsReturnsToken() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setUsername("admin");
        request.setPassword("admin123");

        mockMvc.perform(post("/api/auth/login").contentType("application/json").content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", notNullValue()))
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void loginWithWrongPasswordIsUnauthorized() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setUsername("admin");
        request.setPassword("yanlis-parola");

        mockMvc.perform(post("/api/auth/login").contentType("application/json").content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenObtainedFromLoginGrantsAccessToProtectedEndpoint() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setUsername("admin");
        request.setPassword("admin123");

        String responseBody = mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = objectMapper.readTree(responseBody).get("token").asText();

        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }
}
