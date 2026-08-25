package com.serp.repository;

import com.serp.domain.hr.Employee;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    List<Employee> findByCompanyId(Long companyId);

    Optional<Employee> findByCompanyIdAndEmployeeNo(Long companyId, String employeeNo);

    /** bkz. "PERSONEL FORMU VE FATURA YÖNETİMİ HATA DÜZELTME & REFACTORING" master prompt
     * bölüm 1.B - TC Kimlik No mükerrerlik kontrolü (bkz. EmployeeService#validate). {@code
     * idToExclude} DÜZENLEME (update) senaryosunda kaydın KENDİSİYLE çakışma göstermemesi
     * içindir - null gönderilirse (create) TÜM kayıtlar taranır. */
    Optional<Employee> findFirstByCompanyIdAndTcknAndIdNot(Long companyId, String tckn, Long idToExclude);

    Optional<Employee> findFirstByCompanyIdAndTckn(Long companyId, String tckn);

    /** bkz. sınıf yorumu (Tckn) ile AYNI - E-Posta mükerrerlik kontrolü. */
    Optional<Employee> findFirstByCompanyIdAndEmailIgnoreCaseAndIdNot(Long companyId, String email, Long idToExclude);

    Optional<Employee> findFirstByCompanyIdAndEmailIgnoreCase(Long companyId, String email);
}
