package com.serp.web;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.company.Company;
import com.serp.domain.user.User;
import com.serp.domain.user.UserCompanyMembership;
import com.serp.domain.user.UserRole;
import com.serp.repository.CompanyRepository;
import com.serp.repository.UserCompanyMembershipRepository;
import com.serp.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Çoklu şirket üyeliği: giriş → şirket seçimi → şirket değiştirme; askıdaki şirket ve kapsam (PENDING) koruması.
 * Denetim kaydı ayrı işlemde (REQUIRES_NEW) yazıldığından kullanıcı ve şirketler veritabanında kayıtlı olanlardır
 * (seed admin + geliştirme veritabanındaki ikinci şirket); üyelik ve durum değişiklikleri test işleminde geri alınır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MultiCompanyLoginTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired CompanyRepository companyRepository;
    @Autowired UserCompanyMembershipRepository membershipRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    private User admin;
    private Company home;
    private Company second;

    @BeforeEach
    void setUp() {
        admin = userRepository.findByUsername("admin").orElseThrow();
        // Geliştirme veritabanında admin için 2FA açılmış olabilir; testler parola ile girer (değişiklik test işleminde geri alınır).
        admin.setTotpEnabled(false);
        userRepository.saveAndFlush(admin);
        home = companyRepository.findById(admin.getCompanyId()).orElseThrow();
        second = companyRepository.findAll().stream()
                .filter(c -> !c.getId().equals(home.getId())).findFirst()
                .orElseThrow(() -> new IllegalStateException("Test için ikinci bir şirket gerekir"));
    }

    private void addSecondMembership() {
        UserCompanyMembership m = new UserCompanyMembership();
        m.setUserId(admin.getId());
        m.setCompanyId(second.getId());
        m.setRole(UserRole.MANAGER);
        membershipRepository.save(m);
    }

    private JsonNode login() throws Exception {
        var response = mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andReturn().getResponse();
        assertEquals(200, response.getStatus(), response.getContentAsString());
        return mapper.readTree(response.getContentAsString());
    }

    @Test
    void singleCompanyUserLogsInDirectlyAsBefore() throws Exception {
        JsonNode res = login();
        assertFalse(res.get("requiresCompanySelection").asBoolean());
        assertEquals(home.getId().longValue(), res.get("companyId").asLong());
    }

    @Test
    void multiCompanyUserMustPickCompanyThenSwitch() throws Exception {
        addSecondMembership();

        JsonNode res = login();
        assertTrue(res.get("requiresCompanySelection").asBoolean());
        assertEquals(2, res.get("companies").size());
        String pending = res.get("token").asText();

        // Şirket seçilmeden iş uçlarına erişilemez, seçim uçları açık.
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + pending)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/companies").header("Authorization", "Bearer " + pending))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));

        String selected = mockMvc.perform(post("/api/auth/select-company").header("Authorization", "Bearer " + pending)
                        .contentType("application/json").content("{\"companyId\":" + second.getId() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.companyId").value(second.getId()))
                .andExpect(jsonPath("$.role").value("MANAGER")).andReturn().getResponse().getContentAsString();
        String companyToken = mapper.readTree(selected).get("token").asText();
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + companyToken)).andExpect(status().isOk());

        // Şirket değiştirme: ev şirketine dönüş serbest, üyeliği olmayan şirkete geçiş reddedilir.
        String back = mockMvc.perform(post("/api/auth/switch-company").header("Authorization", "Bearer " + companyToken)
                        .contentType("application/json").content("{\"companyId\":" + home.getId() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.companyId").value(home.getId()))
                .andReturn().getResponse().getContentAsString();
        // Eski oturum değişimle iptal edilir; yeni token ile devam edilir.
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + companyToken)).andExpect(status().isUnauthorized());
        companyToken = mapper.readTree(back).get("token").asText();
        Company stranger = companyRepository.findAll().stream()
                .filter(c -> !c.getId().equals(home.getId()) && !c.getId().equals(second.getId())).findFirst().orElse(null);
        if (stranger != null) {
            mockMvc.perform(post("/api/auth/switch-company").header("Authorization", "Bearer " + companyToken)
                            .contentType("application/json").content("{\"companyId\":" + stranger.getId() + "}"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void suspendedCompanyIsHiddenFromTheChooser() throws Exception {
        addSecondMembership();
        second.setStatus("SUSPENDED");
        second.setSuspendedReason("Ödeme yapılmadı");
        companyRepository.save(second);

        // Askıdaki şirket listelenmez; tek kullanılabilir şirket kaldığından doğrudan girilir.
        JsonNode res = login();
        assertFalse(res.get("requiresCompanySelection").asBoolean());
        assertEquals(home.getId().longValue(), res.get("companyId").asLong());
    }

    @Test
    void userWhoseOnlyCompanyIsSuspendedCannotLogIn() throws Exception {
        home.setStatus("SUSPENDED");
        home.setSuspendedReason("Sözleşme sona erdi");
        companyRepository.save(home);
        mockMvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenOfCompanySuspendedAfterLoginStopsWorking() throws Exception {
        String token = login().get("token").asText();
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        home.setStatus("SUSPENDED");
        companyRepository.save(home);
        mockMvc.perform(get("/api/sales/customers").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }
}
