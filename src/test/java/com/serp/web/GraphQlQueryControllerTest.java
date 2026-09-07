package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.serp.domain.sales.Customer;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.repository.CustomerRepository;
import com.serp.repository.UserRepository;
import com.serp.security.JwtService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * GraphQL uc noktasinin JWT ile calistigini dogrular (bkz. SS15 ek gorev
 * 13). Bu test, Spring GraphQL'in WebMvc tasimasinin istegi Servlet async
 * olarak islemesi yuzunden SecurityContextHolder'daki baglamin ikinci
 * dispatch'e tasinmadigi ve her zaman 401 dondugu gercek bir hatayi
 * kilitler (duzeltme: GraphQlEnabledInterceptor JWT'yi dogrudan header'dan
 * okur, SecurityContextHolder'a bagimli degildir).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GraphQlQueryControllerTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Test
    void authenticatedQueryReturnsCompanyScopedCustomers() throws Exception {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY_ID);
        customer.setCustomerCode("GQL-1");
        customer.setCompanyName("GraphQL Test Musteri");
        customer.setCreatedAt(LocalDateTime.now());
        customerRepository.save(customer);

        String token = jwtService.generateToken(persistUser("graphql.test.user"), null);

        // Ayni token ile art arda iki cagri: async dispatch sonrasi baglamin
        // kaybolmadigini (regresyon) dogrulamak icin.
        for (int i = 0; i < 2; i++) {
            MvcResult result = performGraphQl(token, "{ customers { companyName } }");
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            assertThat(result.getResponse().getContentAsString()).contains("GraphQL Test Musteri");
        }
    }

    @Test
    void queryWithoutTokenIsRejectedBeforeReachingGraphQlEngine() throws Exception {
        MvcResult result = performGraphQl(null, "{ menu { route } }");
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
    }

    /**
     * bkz. test.md SEC-06 - GraphQL sorguları modül RBAC'i de uygular. SALES yetkisi olmayan
     * bir rol {@code customers}/{@code invoices} çekemez (eskiden yalnızca şirket izolasyonu vardı).
     */
    @Test
    void graphQlQuery_enforcesModuleRbac_notJustCompanyIsolation() throws Exception {
        Customer customer = new Customer();
        customer.setCompanyId(COMPANY_ID);
        customer.setCustomerCode("GQL-RBAC-1");
        customer.setCompanyName("SEC06 Müşteri");
        customer.setCreatedAt(LocalDateTime.now());
        customerRepository.save(customer);

        User depo = new User();
        depo.setCompanyId(COMPANY_ID);
        depo.setUsername("graphql.depo.norbac");
        depo.setFullName("Depo");
        depo.setRole(UserRole.DEPO_SORUMLUSU);
        String token = jwtService.generateToken(userRepository.save(depo), null);

        MvcResult result = performGraphQl(token, "{ customers { companyName } }");
        assertThat(result.getResponse().getStatus()).isEqualTo(200); // GraphQL hataları 200 gövdesinde
        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("\"errors\"");
        assertThat(body).doesNotContain("SEC06 Müşteri");
    }

    private MvcResult performGraphQl(String token, String query) throws Exception {
        var requestBuilder = post("/graphql").contentType("application/json").content("{\"query\":\"" + query + "\"}");
        if (token != null) {
            requestBuilder.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mockMvc.perform(requestBuilder).andReturn();
        if (result.getRequest().isAsyncStarted()) {
            result = mockMvc.perform(asyncDispatch(result)).andReturn();
        }
        return result;
    }

    private User persistUser(String username) {
        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername(username);
        user.setFullName("GraphQL Test");
        user.setRole(UserRole.ADMIN);
        return userRepository.save(user);
    }
}
