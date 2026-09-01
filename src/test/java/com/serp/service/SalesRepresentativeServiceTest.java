package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.sales.EmploymentType;
import com.serp.domain.sales.SalesRepresentative;
import com.serp.repository.SalesRepresentativeRepository;
import com.serp.web.dto.CreateSalesRepresentativeRequest;
import com.serp.web.dto.UpdateSalesRepresentativeRequest;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi CRUD + doğrulama testleri. */
@SpringBootTest
@Transactional
class SalesRepresentativeServiceTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesRepresentativeService service;
    @Autowired SalesRepresentativeRepository repository;

    @Test
    void createGeneratesCodeAndListsActiveOnly() {
        SalesRepresentative a = service.create(COMPANY, 1L, req("Ali", "Veli", "EXTERNAL", "5.00", true));
        SalesRepresentative b = service.create(COMPANY, 1L, req("Zeynep", "Kaya", "INTERNAL", "0", false));

        assertThat(a.getCode()).matches("PLS-\\d{3}");
        assertThat(a.getEmploymentType()).isEqualTo(EmploymentType.EXTERNAL);
        assertThat(a.getCommissionRate()).isEqualByComparingTo("5.00");

        assertThat(service.listActive(COMPANY)).extracting(SalesRepresentative::getId).contains(a.getId());
        assertThat(service.listActive(COMPANY)).extracting(SalesRepresentative::getId).doesNotContain(b.getId());
    }

    @Test
    void duplicateCodeRejected() {
        CreateSalesRepresentativeRequest r1 = req("Ali", "Veli", "INTERNAL", "0", true);
        r1.setCode("PLS-DUP");
        service.create(COMPANY, 1L, r1);

        CreateSalesRepresentativeRequest r2 = req("Baska", "Kisi", "INTERNAL", "0", true);
        r2.setCode("PLS-DUP");
        assertThatThrownBy(() -> service.create(COMPANY, 1L, r2))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("zaten kullanımda");
    }

    @Test
    void invalidTcknRejected() {
        CreateSalesRepresentativeRequest r = req("Ali", "Veli", "INTERNAL", "0", true);
        r.setNationalId("12345678901"); // 11 hane ama MOD11 geçersiz
        assertThatThrownBy(() -> service.create(COMPANY, 1L, r))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("MOD11");
    }

    @Test
    void commissionRateOutOfRangeRejected() {
        CreateSalesRepresentativeRequest r = req("Ali", "Veli", "INTERNAL", "150", true);
        assertThatThrownBy(() -> service.create(COMPANY, 1L, r))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("0 ile 100");
    }

    @Test
    void updateKeepsCodeAndSoftDeleteHidesFromActive() {
        SalesRepresentative a = service.create(COMPANY, 1L, req("Ali", "Veli", "INTERNAL", "0", true));
        String code = a.getCode();

        UpdateSalesRepresentativeRequest u = new UpdateSalesRepresentativeRequest();
        u.setFirstName("Ali Rıza");
        u.setLastName("Veli");
        u.setEmploymentType("EXTERNAL");
        u.setCommissionRate(new BigDecimal("2.50"));
        u.setIsActive(true);
        SalesRepresentative updated = service.update(COMPANY, a.getId(), u);
        assertThat(updated.getCode()).isEqualTo(code); // kod değişmez
        assertThat(updated.getFirstName()).isEqualTo("Ali Rıza");
        assertThat(updated.getEmploymentType()).isEqualTo(EmploymentType.EXTERNAL);

        service.softDelete(COMPANY, a.getId());
        assertThat(repository.findByIdAndCompanyIdAndIsDeletedFalse(a.getId(), COMPANY)).isEmpty();
        assertThat(service.listActive(COMPANY)).extracting(SalesRepresentative::getId).doesNotContain(a.getId());
    }

    private CreateSalesRepresentativeRequest req(
            String first, String last, String type, String rate, boolean active) {
        CreateSalesRepresentativeRequest r = new CreateSalesRepresentativeRequest();
        r.setFirstName(first);
        r.setLastName(last);
        r.setEmploymentType(type);
        r.setCommissionRate(new BigDecimal(rate));
        r.setIsActive(active);
        return r;
    }
}
