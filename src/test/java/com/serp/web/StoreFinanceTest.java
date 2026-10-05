package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.accounting.CariMovement;
import com.serp.domain.common.PartyType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CariMovementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontService;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S8b - bayi finans: yalnız yönetici, kullanılabilir limit, ekstre bakiyesi; pasif cari girişi ve açık oturumu kapatır. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreFinanceTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired CustomerRepository customerRepository;
    @Autowired CariMovementRepository movementRepository;
    @Autowired jakarta.persistence.EntityManager em;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    private long seq = System.nanoTime() % 100000;
    private String host;
    private Long sfId;
    private Customer dealer;

    private String shopAndAccount(String dealerRole) {
        if (host == null) {
            entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
            StorefrontDto d = new StorefrontDto();
            d.setCode("S8B-" + (seq++));
            d.setName("Bayi");
            d.setStorefrontType("B2B");
            d.setDomain("fin" + (seq++) + ".example.com");
            StorefrontDto c = storefronts.create(COMPANY, d);
            storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
            sfId = c.getId();
            host = c.getDomain();
            dealer = new Customer();
            dealer.setCompanyId(COMPANY);
            dealer.setCustomerCode("S8B-C-" + (seq++));
            dealer.setCompanyName("Bayi A.Ş.");
            dealer.setRiskLimit(new BigDecimal("1000"));
            dealer.setBalance(new BigDecimal("300"));
            dealer = customerRepository.saveAndFlush(dealer);
        }
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var acc = accounts.createAccount(sf, "B2B_USER", dealerRole, "bayi" + (seq++) + "@ornek.com", PASSWORD, "Bayi Kullanıcı", null, "ACTIVE");
        acc.setCustomerId(dealer.getId());
        em.flush();
        String token = accounts.login(sfId, acc.getEmail(), PASSWORD).rawToken();
        em.flush();
        return token;
    }

    private void movement(String date, String debit, String credit, String text) {
        CariMovement m = new CariMovement();
        m.setCompanyId(COMPANY);
        m.setPartyType(PartyType.CUSTOMER);
        m.setPartyId(dealer.getId());
        m.setSourceType("TEST");
        m.setSourceId(1L);
        m.setMovementDate(LocalDate.parse(date));
        m.setDebit(new BigDecimal(debit));
        m.setCredit(new BigDecimal(credit));
        m.setDescription(text);
        movementRepository.saveAndFlush(m);
    }

    @Test
    void adminSeesBalanceLimitAndStatement_orderer_doesNot() throws Exception {
        String admin = shopAndAccount("ADMIN");
        LocalDate today = LocalDate.now();
        movement(today.minusDays(40).toString(), "500", "0", "Fatura");
        movement(today.minusDays(10).toString(), "0", "200", "Tahsilat");

        mvc.perform(get("/api/store/finance").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(300.0)).andExpect(jsonPath("$.riskLimit").value(1000.0)).andExpect(jsonPath("$.availableLimit").value(700.0));
        mvc.perform(get("/api/store/finance/statement").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].runningBalance").value(500.0)).andExpect(jsonPath("$[1].runningBalance").value(300.0));
        // geçersiz aralık
        mvc.perform(get("/api/store/finance/statement?from=2020-01-01&to=2026-01-01").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().is4xxClientError());

        String orderer = shopAndAccount("ORDERER");
        mvc.perform(get("/api/store/finance").header("X-Store-Host", host).header("Authorization", "Bearer " + orderer)).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/store/finance").header("X-Store-Host", host)).andExpect(status().isUnauthorized());
    }

    @Test
    void inactiveCustomer_blocksLoginAndExistingSessions() throws Exception {
        String token = shopAndAccount("ADMIN");
        mvc.perform(get("/api/store/finance").header("X-Store-Host", host).header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        dealer.setIsActive(false);
        customerRepository.saveAndFlush(dealer);
        // açık oturum artık geçersiz
        mvc.perform(get("/api/store/finance").header("X-Store-Host", host).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        // yeni giriş mesajla reddedilir
        var email = em.createQuery("select a.email from StorefrontAccount a where a.storefrontId = :s", String.class).setParameter("s", sfId).getResultList().get(0);
        org.junit.jupiter.api.Assertions.assertThrows(BusinessRuleViolationException.class, () -> accounts.login(sfId, email, PASSWORD));
        assertThat(true).isTrue();
    }

    @Test
    void requiredTotp_blocksAdminUntilSetup_butNotOrderers() throws Exception {
        String admin = shopAndAccount("ADMIN");
        String orderer = shopAndAccount("ORDERER");
        em.flush();
        jdbc.update("update storefronts set require_dealer_totp = true where id = ?", sfId);
        em.clear();
        mvc.perform(get("/api/store/finance").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("TOTP_SETUP_REQUIRED"));
        mvc.perform(get("/api/store/account/me").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totpSetupRequired").value(true));
        mvc.perform(get("/api/store/account/me").header("X-Store-Host", host).header("Authorization", "Bearer " + orderer)).andExpect(jsonPath("$.totpSetupRequired").value(false));

        jdbc.update("update storefront_accounts set totp_enabled = true where storefront_id = ? and dealer_role = 'ADMIN'", sfId);
        mvc.perform(get("/api/store/finance").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().isOk());
    }
}
