package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.company.Company;
import com.serp.domain.company.FiscalYear;
import com.serp.domain.company.FiscalYearStatus;
import com.serp.repository.CompanyRepository;
import com.serp.repository.FiscalYearRepository;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. test.md BUG-0003 - Yevmiye fişi tarihi, tanımlı hiçbir Mali Yıla düşmüyorsa reddedilir
 * (şirkette EN AZ BİR Mali Yıl tanımlıysa). Hiç Mali Yıl tanımlı değilse kısıt uygulanmaz.
 */
@SpringBootTest
@Transactional
class AccountingPeriodFiscalYearBoundsTest {

    @Autowired AccountingPeriodLockService service;
    @Autowired CompanyRepository companyRepository;
    @Autowired FiscalYearRepository fiscalYearRepository;

    private Long newCompany() {
        Company c = new Company();
        c.setName("[TEST_QA] BUG-0003 " + System.nanoTime());
        c.setDefaultCurrency("TRY");
        return companyRepository.save(c).getId();
    }

    private void openYear(Long companyId, int year) {
        FiscalYear fy = new FiscalYear();
        fy.setCompanyId(companyId);
        fy.setYear(year);
        fy.setStartDate(LocalDate.of(year, 1, 1));
        fy.setEndDate(LocalDate.of(year, 12, 31));
        fy.setStatus(FiscalYearStatus.OPEN);
        fiscalYearRepository.save(fy);
    }

    @Test
    void dateOutsideAllDefinedFiscalYears_isRejected() {
        Long companyId = newCompany();
        openYear(companyId, 2026);

        assertThatThrownBy(() -> service.assertDateWithinDefinedFiscalYear(companyId, LocalDate.of(2025, 6, 15)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Mali Yıl");
        assertThatThrownBy(() -> service.assertDateWithinDefinedFiscalYear(companyId, LocalDate.of(3000, 1, 1)))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.assertDateWithinDefinedFiscalYear(companyId, LocalDate.of(2030, 5, 5)))
                .isInstanceOf(BusinessRuleViolationException.class);

        // aynı Mali Yıl içindeki tarih geçer
        assertThatCode(() -> service.assertDateWithinDefinedFiscalYear(companyId, LocalDate.of(2026, 6, 1)))
                .doesNotThrowAnyException();
    }

    @Test
    void companyWithNoFiscalYear_anyDatePasses_backwardCompatible() {
        Long companyId = newCompany();
        assertThat(fiscalYearRepository.existsByCompanyId(companyId)).isFalse();

        assertThatCode(() -> service.assertDateWithinDefinedFiscalYear(companyId, LocalDate.of(2019, 3, 3)))
                .doesNotThrowAnyException();
        assertThatCode(() -> service.assertDateWithinDefinedFiscalYear(companyId, LocalDate.of(2099, 3, 3)))
                .doesNotThrowAnyException();
    }
}
