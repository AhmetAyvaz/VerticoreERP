package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.domain.user.UserRole;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-SEC-001] IDOR / [TC-DATA-026] parametre kombinasyonu /
 * [TC-SEC-021] enjeksiyon). Çapraz-şirket erişim engeli + serbest metin / arama enjeksiyonu.
 */
@SpringBootTest
@Transactional
class Madde135SecurityIsolationTest {

    private static final Long COMPANY_1 = 1L;
    private static final Long COMPANY_2 = 999_001L;

    @Autowired CustomerController customerController;
    @Autowired CustomerRepository customerRepository;

    private long seq = System.nanoTime() % 100000;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(Long companyId) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(42L, companyId, "u" + companyId, UserRole.ADMIN, 1L), "x", List.of()));
    }

    @Test
    void crossCompanyCustomerGet_returns404_notOtherCompanyData() {
        authenticate(COMPANY_1);
        Customer c = new Customer();
        c.setCompanyId(COMPANY_1);
        c.setCustomerCode("SEC-" + (seq++));
        c.setCompanyName("Şirket 1 Müşterisi");
        Long id = customerRepository.saveAndFlush(c).getId();

        // aynı şirket → görülür
        assertThat(customerController.get(id).getStatusCode()).isEqualTo(HttpStatus.OK);

        // farklı şirket kullanıcısı → 404 (IDOR engellendi)
        authenticate(COMPANY_2);
        assertThat(customerController.get(id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void customerSearch_isCompanyScoped_andInjectionSafe() {
        authenticate(COMPANY_1);
        Customer c = new Customer();
        c.setCompanyId(COMPANY_1);
        c.setCustomerCode("SEC-XSS-" + (seq++));
        // [TC-SEC-021] - tehlikeli görünen serbest metin ham olarak saklanır (JSX/şablon kaçışı katmanı ayrı).
        c.setCompanyName("<script>alert(1)</script> O'Brien & Co %_");
        Long id = customerRepository.saveAndFlush(c).getId();

        // arama parametresi SQL'e string olarak binding'lenir - '%', '_', tek tırnak enjeksiyon yapmaz
        var page = customerController.search(0, 10, "'; DROP TABLE customers; --");
        assertThat(page.content()).isNotNull();

        // metin verbatim saklanmış (kayıp/dönüşüm yok)
        assertThat(customerRepository.findById(id).orElseThrow().getCompanyName())
                .isEqualTo("<script>alert(1)</script> O'Brien & Co %_");

        // farklı şirket araması bu kaydı görmez
        authenticate(COMPANY_2);
        assertThat(customerController.search(0, 50, "Brien").content()).isEmpty();
    }
}
