package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.PageDto;
import com.serp.service.StorefrontPlatformService;
import com.serp.service.StorefrontService;
import com.serp.web.dto.StorefrontDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S4a - Store API: Host→vitrin, kimliksiz erişim, kayıt→doğrulama→giriş→oturum, vitrinler arası jeton engeli, askı/bakım, oran sınırı. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreApiTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService catalog;
    @Autowired StorefrontPlatformService platform;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private String host() {
        return "mag" + (seq++) + ".example.com";
    }

    private StorefrontDto storefront(String host, String status) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S4A-" + (seq++));
        d.setName("Store API Vitrini");
        d.setStorefrontType("B2C");
        d.setDomain(host);
        StorefrontDto c = storefronts.create(COMPANY, d);
        if (!"DRAFT".equals(status)) {
            storefronts.setStatusByPlatform(COMPANY, c.getId(), status);
        }
        for (PageDto p : catalog.listPages(COMPANY, c.getId())) {
            catalog.updatePage(COMPANY, p.id(), new PageDto(p.id(), p.storefrontId(), p.pageType(), p.slug(), p.title(), "Metin", true, true, p.sortOrder(), p.isRequired()));
        }
        em.flush();
        return c;
    }

    private JsonNode postJson(String host, String path, String body, String token, int expected) throws Exception {
        var rb = post(path).header("X-Store-Host", host).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            rb.header("Authorization", "Bearer " + token);
        }
        MvcResult r = mvc.perform(rb).andExpect(status().is(expected)).andReturn();
        String s = r.getResponse().getContentAsString();
        return s.isBlank() ? json.createObjectNode() : json.readTree(s);
    }

    @Test
    void config_isPublicByHost_hidesInternalFields_andHidesDraftOrUnknownStores() throws Exception {
        String h = host();
        storefront(h, "TEST");
        mvc.perform(get("/api/store/config").header("X-Store-Host", h.toUpperCase(java.util.Locale.ROOT) + ":443"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.type").value("B2C")).andExpect(jsonPath("$.test").value(true))
                .andExpect(jsonPath("$.pages.length()").value(5)).andExpect(jsonPath("$.warehouseId").doesNotExist())
                .andExpect(jsonPath("$.defaultRiskLimit").doesNotExist()).andExpect(jsonPath("$.paymentIntegrationId").doesNotExist());
        mvc.perform(get("/api/store/config").header("X-Store-Host", "yok.example.com")).andExpect(status().isNotFound());
        mvc.perform(get("/api/store/config").header("X-Store-Host", "../etc/passwd")).andExpect(status().isNotFound());
        String draftHost = host();
        storefront(draftHost, "DRAFT");
        mvc.perform(get("/api/store/config").header("X-Store-Host", draftHost)).andExpect(status().isNotFound());
        mvc.perform(get("/api/store/pages/gizlilik-ve-kvkk").header("X-Store-Host", h)).andExpect(status().isOk()).andExpect(jsonPath("$.body").value("Metin"));
        mvc.perform(get("/api/store/pages/yok").header("X-Store-Host", h)).andExpect(status().isNotFound());
    }

    @Test
    void registerVerifyLoginMe_flow_andTokensDoNotCrossStorefronts() throws Exception {
        String h1 = host();
        String h2 = host();
        storefront(h1, "TEST");
        storefront(h2, "TEST");
        String mail = "api" + (seq++) + "@ornek.com";
        String reg = "{\"email\":\"" + mail + "\",\"password\":\"" + PASSWORD + "\",\"fullName\":\"Api Test\",\"membershipTerms\":true,\"kvkkNotice\":true}";

        postJson(h1, "/api/store/auth/register", "{\"email\":\"" + mail + "\",\"password\":\"" + PASSWORD + "\"}", null, 400);
        JsonNode r = postJson(h1, "/api/store/auth/register", reg, null, 200);
        String verifyToken = r.get("devVerificationToken").asText();
        postJson(h1, "/api/store/auth/login", "{\"email\":\"" + mail + "\",\"password\":\"" + PASSWORD + "\"}", null, 400);
        postJson(h1, "/api/store/auth/verify-email", "{\"token\":\"" + verifyToken + "\"}", null, 200);
        em.flush();
        String token = postJson(h1, "/api/store/auth/login", "{\"email\":\"" + mail + "\",\"password\":\"" + PASSWORD + "\"}", null, 200).get("token").asText();
        em.flush();

        mvc.perform(get("/api/store/account/me").header("X-Store-Host", h1).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(mail)).andExpect(jsonPath("$.impersonated").value(false));
        mvc.perform(get("/api/store/account/me").header("X-Store-Host", h1)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/store/account/me").header("X-Store-Host", h2).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/store/account/me").header("X-Store-Host", h1).header("Authorization", "Bearer uydurma")).andExpect(status().isUnauthorized());

        postJson(h1, "/api/store/auth/logout", "{}", token, 200);
        mvc.perform(get("/api/store/account/me").header("X-Store-Host", h1).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void devTokensAreReturnedOnlyInTestMode_andForgotPasswordNeverRevealsAccounts() throws Exception {
        String h = host();
        StorefrontDto sf = storefront(h, "TEST");
        String mail = "unut" + (seq++) + "@ornek.com";
        postJson(h, "/api/store/auth/register", "{\"email\":\"" + mail + "\",\"password\":\"" + PASSWORD + "\",\"membershipTerms\":true,\"kvkkNotice\":true}", null, 200);
        assertThat(postJson(h, "/api/store/auth/forgot-password", "{\"email\":\"yok@ornek.com\"}", null, 200).has("devResetToken")).isFalse();

        storefronts.setStatusByPlatform(COMPANY, sf.getId(), "LIVE");
        em.flush();
        JsonNode regLive = postJson(h, "/api/store/auth/register",
                "{\"email\":\"canli" + (seq++) + "@ornek.com\",\"password\":\"" + PASSWORD + "\",\"membershipTerms\":true,\"kvkkNotice\":true}", null, 200);
        assertThat(regLive.has("devVerificationToken")).isFalse();
    }

    @Test
    void suspendedAndMaintenanceStoresAreUnavailable_andRateLimitingKicksIn() throws Exception {
        String h = host();
        StorefrontDto sf = storefront(h, "TEST");
        platform.setMaintenance(COMPANY, sf.getId(), true);
        em.flush();
        mvc.perform(get("/api/store/config").header("X-Store-Host", h)).andExpect(status().isOk()).andExpect(jsonPath("$.maintenance").value(true));
        mvc.perform(get("/api/store/pages/gizlilik-ve-kvkk").header("X-Store-Host", h)).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.errorCode").value("MAINTENANCE"));
        platform.setMaintenance(COMPANY, sf.getId(), false);
        storefronts.setStatusByPlatform(COMPANY, sf.getId(), "SUSPENDED");
        em.flush();
        mvc.perform(get("/api/store/config").header("X-Store-Host", h)).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.errorCode").value("STORE_SUSPENDED"));

        String limited = host();
        storefront(limited, "TEST");
        int tooMany = 0;
        for (int i = 0; i < 8; i++) {
            MvcResult r = mvc.perform(post("/api/store/auth/forgot-password").header("X-Store-Host", limited).header("X-Store-Client-IP", "203.0.113." + seq)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"x@ornek.com\"}")).andReturn();
            if (r.getResponse().getStatus() == 429) {
                tooMany++;
            }
        }
        assertThat(tooMany).isGreaterThanOrEqualTo(3);
    }
}
