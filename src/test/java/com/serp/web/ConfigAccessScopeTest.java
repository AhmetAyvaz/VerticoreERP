package com.serp.web;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.UserRepository;
import com.serp.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Yapılandırma erişimi (configOnly): destek oturumundan farklı - yalnızca SYSTEM.* uçlarına yazabilir, şirketin
 * diğer verilerine (finans, satış...) hiç erişemez (GET dahil) - "şirketin ortamına girmez" ilkesi.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ConfigAccessScopeTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired JwtService jwtService;

    private String configToken() {
        User user = new User();
        user.setCompanyId(1L);
        user.setUsername("config.test." + System.nanoTime());
        user.setFullName("Config Test");
        user.setRole(UserRole.ADMIN);
        user = userRepository.save(user);
        return "Bearer " + jwtService.generateConfigToken(user, null, 1L, 30);
    }

    @Test
    void configOnlyCanWriteSystemButNotOtherCompanyData() throws Exception {
        String token = configToken();

        mockMvc.perform(put("/api/settings/parameters/SALES_INV_DEFAULT_DUE_DAYS").header("Authorization", token)
                        .contentType("application/json").content("{\"value\":\"30\"}"))
                .andExpect(status().is(not(403)));

        mockMvc.perform(get("/api/finance/payments").header("Authorization", token))
                .andExpect(status().isForbidden());
    }
}
