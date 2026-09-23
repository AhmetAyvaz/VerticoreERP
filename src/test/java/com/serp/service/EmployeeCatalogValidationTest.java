package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.hr.Employee;
import com.serp.repository.EmployeeRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * test.md IK-05 - Çalışma Türü / Departman / Unvan İK Kurulum kataloğundan gelmeli; katalog dışı değer (ör.
 * "BELİRSİZ_SÜRELİ") eskiden serbestçe yazılıp listede ham kod olarak görünüyordu.
 */
@SpringBootTest
@Transactional
class EmployeeCatalogValidationTest {

    private static final Long COMPANY = 1L; // katalog: TAM_ZAMANLI / YARI_ZAMANLI / STAJYER

    @Autowired EmployeeService employeeService;
    @Autowired EmployeeRepository employeeRepository;

    private Employee request(String employmentType) {
        Employee e = new Employee();
        e.setFullName("IK05 Test " + System.nanoTime() % 100000);
        e.setHireDate(LocalDate.of(2026, 1, 1));
        e.setBaseNetSalary(new BigDecimal("30000"));
        e.setEmploymentType(employmentType);
        return e;
    }

    @Test
    void employmentType_mustBeAnActiveCatalogItem() {
        assertThatThrownBy(() -> employeeService.create(COMPANY, request("BELİRSİZ_SÜRELİ")))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Geçersiz Çalışma Türü")
                .hasMessageContaining("BELİRSİZ_SÜRELİ");

        assertThat(employeeService.create(COMPANY, request("YARI_ZAMANLI")).getEmploymentType()).isEqualTo("YARI_ZAMANLI");
        // boş → varsayılan (katalogda var)
        assertThat(employeeService.create(COMPANY, request(null)).getEmploymentType()).isEqualTo("TAM_ZAMANLI");
    }

    @Test
    void departmentAndTitle_areValidatedWhenGiven() {
        Employee dep = request("TAM_ZAMANLI");
        dep.setDepartment("OLMAYAN_DEPARTMAN");
        assertThatThrownBy(() -> employeeService.create(COMPANY, dep))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Geçersiz Departman");

        Employee title = request("TAM_ZAMANLI");
        title.setJobTitle("OLMAYAN_UNVAN");
        assertThatThrownBy(() -> employeeService.create(COMPANY, title))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Geçersiz Unvan");
    }

    @Test
    void existingLegacyValue_canBeKeptOnUpdate_butNotChangedToAnotherInvalidOne() {
        Employee legacy = request("TAM_ZAMANLI");
        legacy.setCompanyId(COMPANY);
        legacy.setEmployeeNo("IK05-" + (System.nanoTime() % 1_000_000));
        legacy.setStatus(com.serp.domain.hr.EmployeeStatus.ACTIVE);
        legacy.setEmploymentType("BELIRSIZ_SURELI"); // eski veri - doğrulamadan önce yazılmış
        legacy = employeeRepository.saveAndFlush(legacy);

        Employee same = request("BELIRSIZ_SURELI");
        same.setFullName(legacy.getFullName() + " Düzenlendi");
        assertThat(employeeService.update(COMPANY, legacy.getId(), same).getFullName()).endsWith("Düzenlendi");

        Long id = legacy.getId();
        assertThatThrownBy(() -> employeeService.update(COMPANY, id, request("SOZLESMELI")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Geçersiz Çalışma Türü");
        assertThat(employeeService.update(COMPANY, id, request("STAJYER")).getEmploymentType()).isEqualTo("STAJYER");
    }
}
