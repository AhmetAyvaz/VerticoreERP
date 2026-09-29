package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.company.FiscalYearStatus;
import com.serp.web.dto.CompanyProfileDto;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. CompanyProvisioningService#seedCurrentFiscalYear - yeni şirket önceden hiçbir Mali Yıl'a
 * sahip olmadan açılıyordu; ilk kayıt tarih doğrulamasında tıkanıyordu. */
@SpringBootTest
@Transactional
class CompanyProvisioningFiscalYearTest {

    @Autowired CompanyProvisioningService companyProvisioningService;
    @Autowired FiscalYearService fiscalYearService;
    @Autowired com.serp.repository.CompanyRepository companyRepository;

    @Test
    void newCompanyGetsCurrentCalendarYearOpenFiscalYear() {
        Long systemReferenceId = companyRepository.findByIsSystemReferenceTrue().orElseThrow().getId();
        CompanyProfileDto profile = new CompanyProfileDto();
        profile.setName("Mali Yıl Test A.Ş. " + System.nanoTime());

        var result = companyProvisioningService.createCompany(systemReferenceId, profile, "Test Yönetici", "fytest_" + System.nanoTime());
        Long newCompanyId = result.company().getId();

        var years = fiscalYearService.list(newCompanyId);
        assertThat(years).hasSize(1);
        assertThat(years.get(0).getStartDate()).isEqualTo(LocalDate.of(LocalDate.now().getYear(), 1, 1));
        assertThat(years.get(0).getEndDate()).isEqualTo(LocalDate.of(LocalDate.now().getYear(), 12, 31));
        assertThat(years.get(0).getStatus()).isEqualTo(FiscalYearStatus.OPEN);
    }
}
