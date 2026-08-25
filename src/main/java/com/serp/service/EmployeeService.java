package com.serp.service;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.EmploymentType;
import com.serp.repository.EmployeeRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.A (Personel Listesi / Özlük
 * Yönetimi). "İşten Çıkarma (Soft-Delete Guard)" - bu serviste (ve hiçbir çağıranında)
 * {@code employeeRepository.delete(...)}/{@code deleteById(...)} HİÇ ÇAĞRILMAZ; {@link
 * #terminate} yalnızca {@code status}u {@link EmployeeStatus#TERMINATED}e çeker.
 */
@Service
public class EmployeeService {

    private final EmployeeRepository employeeRepository;

    public EmployeeService(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    public List<Employee> list(Long companyId) {
        return employeeRepository.findByCompanyId(companyId);
    }

    @Transactional
    public Employee create(Long companyId, Employee request) {
        validate(request);
        Employee employee = new Employee();
        employee.setCompanyId(companyId);
        employee.setEmployeeNo(
                request.getEmployeeNo() != null && !request.getEmployeeNo().isBlank() ? request.getEmployeeNo().trim() : nextEmployeeNo(companyId));
        applyFields(employee, request);
        employee.setCreatedAt(LocalDateTime.now());
        return employeeRepository.save(employee);
    }

    @Transactional
    public Employee update(Long companyId, Long id, Employee request) {
        Employee employee = employeeRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadi: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadi: id=" + id);
        }
        validate(request);
        applyFields(employee, request);
        return employeeRepository.save(employee);
    }

    /** bkz. sınıf yorumu - "İşten Çıkarma". Pasif personeller bordro dönemi oluşturulurken
     * {@link PayrollService#generatePeriod} tarafından OTOMATİK dışlanır (bkz. o servis). */
    @Transactional
    public Employee terminate(Long companyId, Long id, LocalDate terminationDate) {
        Employee employee = employeeRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadi: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadi: id=" + id);
        }
        employee.setStatus(EmployeeStatus.TERMINATED);
        employee.setTerminationDate(terminationDate == null ? LocalDate.now() : terminationDate);
        return employeeRepository.save(employee);
    }

    @Transactional
    public Employee reactivate(Long companyId, Long id) {
        Employee employee = employeeRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadi: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadi: id=" + id);
        }
        employee.setStatus(EmployeeStatus.ACTIVE);
        employee.setTerminationDate(null);
        return employeeRepository.save(employee);
    }

    /** bkz. GÖREV bölüm 3.B "Hak Ediş ve Bakiye Kontrolü" - "İşe giriş tarihinden itibaren
     * kıdem yılı hesaplanır (1-5 Yıl: 14 Gün, 5-15 Yıl: 20 Gün vb.)". 4857 Sayılı İş Kanunu
     * m.53'ün TAM kademeli tablosu (1-5 yıl: 14, 5-15 yıl: 20, 15+ yıl: 26 gün) uygulanır -
     * kıdem 1 yıldan azsa (henüz hak ediş doğmamış) 0 döner. */
    public int annualLeaveEntitlementDays(Employee employee, LocalDate asOf) {
        if (employee.getHireDate() == null) {
            return 0;
        }
        int seniorityYears = Period.between(employee.getHireDate(), asOf).getYears();
        if (seniorityYears < 1) {
            return 0;
        }
        if (seniorityYears < 5) {
            return 14;
        }
        if (seniorityYears < 15) {
            return 20;
        }
        return 26;
    }

    private void validate(Employee request) {
        if (request.getFullName() == null || request.getFullName().isBlank()) {
            throw new BusinessRuleViolationException("Ad Soyad zorunludur");
        }
        if (request.getHireDate() == null) {
            throw new BusinessRuleViolationException("İşe Giriş Tarihi zorunludur");
        }
        // bkz. sınıf yorumu ve GÖREV bölüm 3.A "TC No & IBAN Validasyonu" - TCKN girildiyse
        // TAM 11 hane + MOD11 zorunlu (boş bırakılabilir - henüz TCKN'si girilmemiş kayıt).
        String tckn = request.getTckn();
        if (tckn != null && !tckn.isBlank()) {
            if (!tckn.matches("\\d{11}")) {
                throw new BusinessRuleViolationException("TC Kimlik No 11 haneli olmalıdır");
            }
            if (!TcknValidator.isValidMod11(tckn)) {
                throw new BusinessRuleViolationException("Geçersiz TC Kimlik No (MOD11 doğrulaması başarısız)");
            }
        }
        if (request.getBaseNetSalary() != null && request.getBaseNetSalary().signum() < 0) {
            throw new BusinessRuleViolationException("Net Maaş negatif olamaz");
        }
    }

    private void applyFields(Employee employee, Employee request) {
        employee.setFullName(request.getFullName().trim());
        employee.setTckn(request.getTckn() == null || request.getTckn().isBlank() ? null : request.getTckn().trim());
        // bkz. GÖREV bölüm 3.A "IBAN alanı TR formatı maskesi" - depolanan değer her zaman
        // sanitize edilmiş (yalnızca alfa-nümerik) haldedir, format/maskeleme SALT UI'dadır
        // (bkz. web/src/utils/iban.ts sanitizeIban - IBAN Bypass, madde 72 ile TUTARLI).
        employee.setIban(request.getIban() == null ? null : request.getIban().replaceAll("[^A-Za-z0-9]", "").toUpperCase());
        employee.setDepartment(request.getDepartment());
        employee.setJobTitle(request.getJobTitle());
        employee.setEmploymentType(request.getEmploymentType() == null ? EmploymentType.TAM_ZAMANLI : request.getEmploymentType());
        employee.setHireDate(request.getHireDate());
        employee.setBaseNetSalary(request.getBaseNetSalary() == null ? BigDecimal.ZERO : request.getBaseNetSalary());
        employee.setPhone(request.getPhone());
        employee.setEmail(request.getEmail());
    }

    private String nextEmployeeNo(Long companyId) {
        long count = employeeRepository.findByCompanyId(companyId).size() + 1L;
        return String.format("PER-%06d", count);
    }
}
