package com.serp.service;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.parameter.MasterDataItem;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.MasterDataItemRepository;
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
    private final DocumentSequenceService documentSequenceService;
    private final DocumentNumberingService documentNumberingService;
    private final MasterDataItemRepository masterDataItemRepository;

    public EmployeeService(
            EmployeeRepository employeeRepository,
            DocumentSequenceService documentSequenceService,
            DocumentNumberingService documentNumberingService,
            MasterDataItemRepository masterDataItemRepository) {
        this.employeeRepository = employeeRepository;
        this.documentSequenceService = documentSequenceService;
        this.documentNumberingService = documentNumberingService;
        this.masterDataItemRepository = masterDataItemRepository;
    }

    public List<Employee> list(Long companyId) {
        return employeeRepository.findByCompanyId(companyId);
    }

    /** bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
     * bölüm 1 - tam sayfa Düzenle formu (`/hr/operations/employees/:id/edit`) artık liste
     * yanıtından değil, tek bir personeli getiren bu uçtan yüklenir (bkz. CustomerFormPage.tsx
     * `GET /api/sales/customers/{id}` ile AYNI desen). */
    public Employee getById(Long companyId, Long id) {
        Employee employee = employeeRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadı: id=" + id);
        }
        return employee;
    }

    @Transactional
    public Employee create(Long companyId, Employee request) {
        validate(companyId, null, request);
        validateCatalogFields(companyId, null, request);
        Employee employee = new Employee();
        employee.setCompanyId(companyId);
        String requestedNo = request.getEmployeeNo() == null ? null : request.getEmployeeNo().trim();
        if (requestedNo == null || requestedNo.isBlank()) {
            // bkz. GÖREV bölüm 1.B - "Sicil No boş bırakıldığında backend otomatik benzersiz
            // sicil no üretsin": bkz. #nextEmployeeNo (artik document_sequences ile atomik).
            employee.setEmployeeNo(nextEmployeeNo(companyId));
        } else {
            // bkz. GÖREV bölüm 1.B - elle girilen Sicil No da mükerrerse (UNIQUE(company_id,
            // employee_no) - bkz. V47) HTTP 409/konsol hatası yerine anlaşılır bir mesajla
            // engellenir (bkz. sınıf yorumu, PersonnelListPage.tsx save() artık bu mesajı
            // form üzerinde gösterir).
            if (employeeRepository.findByCompanyIdAndEmployeeNo(companyId, requestedNo).isPresent()) {
                throw new BusinessRuleViolationException("Bu Sicil No (" + requestedNo + ") zaten kullanılıyor");
            }
            employee.setEmployeeNo(requestedNo);
        }
        applyFields(employee, request);
        employee.setCreatedAt(LocalDateTime.now());
        return employeeRepository.save(employee);
    }

    @Transactional
    public Employee update(Long companyId, Long id, Employee request) {
        Employee employee = employeeRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadı: id=" + id);
        }
        validate(companyId, id, request);
        validateCatalogFields(companyId, employee, request);
        applyFields(employee, request);
        return employeeRepository.save(employee);
    }

    /** bkz. sınıf yorumu - "İşten Çıkarma". Pasif personeller bordro dönemi oluşturulurken
     * {@link PayrollService#generatePeriod} tarafından OTOMATİK dışlanır (bkz. o servis).
     * bkz. "PERSONEL KARTLARI PAGE-BASED REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt
     * bölüm 4 (V50) - {@code reason} eklendi (eskiden yalnızca tarih alınıyordu). */
    @Transactional
    public Employee terminate(Long companyId, Long id, LocalDate terminationDate, String reason) {
        Employee employee = employeeRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadı: id=" + id);
        }
        employee.setStatus(EmployeeStatus.TERMINATED);
        employee.setTerminationDate(terminationDate == null ? LocalDate.now() : terminationDate);
        employee.setTerminationReason(reason == null || reason.isBlank() ? null : reason.trim());
        return employeeRepository.save(employee);
    }

    @Transactional
    public Employee reactivate(Long companyId, Long id) {
        Employee employee = employeeRepository.findById(id).filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId())).orElseThrow(() -> new IllegalArgumentException("Personel bulunamadı: id=" + id));
        if (!companyId.equals(employee.getCompanyId())) {
            throw new IllegalArgumentException("Personel bulunamadı: id=" + id);
        }
        employee.setStatus(EmployeeStatus.ACTIVE);
        employee.setTerminationDate(null);
        employee.setTerminationReason(null);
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
        int days;
        if (seniorityYears < 5) {
            days = 14;
        } else if (seniorityYears < 15) {
            days = 20;
        } else {
            days = 26;
        }
        // bkz. PROGRESS madde 135 BÖLÜM D ([TC-PUANTAJ-006]) - 4857/53: 18 yaşından küçük ve
        // 50 yaşından büyük işçilere yıllık izin en az 20 gün.
        if (employee.getBirthDate() != null) {
            int age = Period.between(employee.getBirthDate(), asOf).getYears();
            if ((age < 18 || age > 50) && days < 20) {
                days = 20;
            }
        }
        return days;
    }

    private static final java.util.regex.Pattern EMAIL_PATTERN =
            java.util.regex.Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /** bkz. GÖREV bölüm 1.B - "TC Kimlik No veya E-Posta mükerrerlik kontrolleri backend'de
     * düzgün ele alınacak; çakışma durumunda kullanıcıya konsol hatası yerine form üzerinde
     * anlaşılır bir validasyon mesajı gösterilecektir" - {@code employeeId} DÜZENLEME
     * senaryosunda kaydın kendisiyle çakışma göstermemesi için null olmayabilir (bkz. #update). */
    private void validate(Long companyId, Long employeeId, Employee request) {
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
            boolean tcknTaken = employeeId == null
                    ? employeeRepository.findFirstByCompanyIdAndTckn(companyId, tckn).isPresent()
                    : employeeRepository.findFirstByCompanyIdAndTcknAndIdNot(companyId, tckn, employeeId).isPresent();
            if (tcknTaken) {
                throw new BusinessRuleViolationException("Bu TC Kimlik No ile kayıtlı başka bir personel zaten var");
            }
        }
        // bkz. GÖREV bölüm 1.B - E-Posta biçim + mükerrerlik kontrolü (boş bırakılabilir).
        String email = request.getEmail();
        if (email != null && !email.isBlank()) {
            if (!EMAIL_PATTERN.matcher(email.trim()).matches()) {
                throw new BusinessRuleViolationException("Geçersiz E-Posta adresi");
            }
            boolean emailTaken = employeeId == null
                    ? employeeRepository.findFirstByCompanyIdAndEmailIgnoreCase(companyId, email.trim()).isPresent()
                    : employeeRepository.findFirstByCompanyIdAndEmailIgnoreCaseAndIdNot(companyId, email.trim(), employeeId).isPresent();
            if (emailTaken) {
                throw new BusinessRuleViolationException("Bu E-Posta adresi ile kayıtlı başka bir personel zaten var");
            }
        }
        if (request.getBaseNetSalary() != null && request.getBaseNetSalary().signum() < 0) {
            throw new BusinessRuleViolationException("Net Maaş negatif olamaz");
        }
        // bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-001]) - SGK meslek kodu APHB için
        // ISCO-08 formatında (rakam, tipik 4-8 hane); girildiyse biçim doğrulanır.
        String occ = request.getOccupationCode();
        if (occ != null && !occ.isBlank() && !occ.trim().matches("\\d{4,10}")) {
            throw new BusinessRuleViolationException("Meslek Kodu (ISCO-08) yalnızca rakam ve 4-10 hane olmalıdır");
        }
    }

    /**
     * test.md IK-05 - Çalışma Türü (zorunlu; boşsa TAM_ZAMANLI varsayılır), Departman ve Unvan (isteğe bağlı) İK
     * Kurulum kataloğundaki (master_data_items) AKTİF bir öğe olmalı. Eskiden serbest metin olarak yazılabiliyor,
     * listede ham kod ("BELİRSİZ_SÜRELİ") görünüyordu. Düzenlemede kaydın katalog DIŞI eski değeri DEĞİŞTİRİLMEDEN
     * gönderilirse kabul edilir (formun withPreservedValue davranışı - eski kayıt kaydedilebilsin), yeni/değişen değer
     * katalogdan olmalıdır.
     */
    private void validateCatalogFields(Long companyId, Employee existing, Employee request) {
        String employmentType = blankToNull(request.getEmploymentType());
        requireCatalogValue(companyId, "HR_EMPLOYMENT_TYPE", "Çalışma Türü",
                employmentType == null ? "TAM_ZAMANLI" : employmentType,
                existing == null ? null : existing.getEmploymentType());
        String department = blankToNull(request.getDepartment());
        if (department != null) {
            requireCatalogValue(companyId, "HR_DEPARTMENT", "Departman", department,
                    existing == null ? null : existing.getDepartment());
        }
        String jobTitle = blankToNull(request.getJobTitle());
        if (jobTitle != null) {
            requireCatalogValue(companyId, "HR_JOB_TITLE", "Unvan", jobTitle, existing == null ? null : existing.getJobTitle());
        }
    }

    private void requireCatalogValue(Long companyId, String category, String label, String value, String previousValue) {
        if (value.equals(previousValue)) {
            return;
        }
        List<MasterDataItem> items =
                masterDataItemRepository.findByCompanyIdAndCategoryAndIsActiveTrueOrderByDisplayOrderAscNameAsc(companyId, category);
        // Frontend (useMasterData#masterDataValue) öğenin kodunu, kodu yoksa adını gönderir.
        boolean known = items.stream().anyMatch(i -> value.equals(
                i.getCode() != null && !i.getCode().isBlank() ? i.getCode() : i.getName()));
        if (!known) {
            throw new BusinessRuleViolationException("Geçersiz " + label + ": '" + value + "'. İK > Kurulum ekranındaki "
                    + label + " listesinden aktif bir değer seçin.");
        }
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private void applyFields(Employee employee, Employee request) {
        employee.setPersonnelNo(request.getPersonnelNo() == null || request.getPersonnelNo().isBlank()
                ? null : request.getPersonnelNo().trim());
        employee.setFullName(request.getFullName().trim());
        employee.setTckn(request.getTckn() == null || request.getTckn().isBlank() ? null : request.getTckn().trim());
        // bkz. GÖREV bölüm 3.A "IBAN alanı TR formatı maskesi" - depolanan değer her zaman
        // sanitize edilmiş (yalnızca alfa-nümerik) haldedir, format/maskeleme SALT UI'dadır
        // (bkz. web/src/utils/iban.ts sanitizeIban - IBAN Bypass, madde 72 ile TUTARLI).
        employee.setIban(request.getIban() == null ? null : request.getIban().replaceAll("[^A-Za-z0-9]", "").toUpperCase());
        employee.setDepartment(request.getDepartment());
        employee.setJobTitle(request.getJobTitle());
        employee.setEmploymentType(request.getEmploymentType() == null || request.getEmploymentType().isBlank() ? "TAM_ZAMANLI" : request.getEmploymentType());
        employee.setHireDate(request.getHireDate());
        employee.setBaseNetSalary(request.getBaseNetSalary() == null ? BigDecimal.ZERO : request.getBaseNetSalary());
        // bkz. PROGRESS madde 132 FAZ A - yasal bordro özlük
        employee.setSalaryType(request.getSalaryType() == null || request.getSalaryType().isBlank() ? "NET" : request.getSalaryType());
        employee.setGrossSalary(request.getGrossSalary() == null ? BigDecimal.ZERO : request.getGrossSalary());
        employee.setDisabilityDegree(request.getDisabilityDegree() == null ? 0 : request.getDisabilityDegree());
        employee.setBesStatus(request.getBesStatus() == null || request.getBesStatus().isBlank() ? "HARIC" : request.getBesStatus());
        employee.setSgkRegistrationNo(request.getSgkRegistrationNo());
        employee.setMaritalStatus(request.getMaritalStatus());
        employee.setChildCount(request.getChildCount() == null ? 0 : request.getChildCount());
        employee.setSpouseWorking(request.getSpouseWorking() != null && request.getSpouseWorking());
        employee.setBirthDate(request.getBirthDate());
        employee.setGender(request.getGender());
        employee.setOccupationCode(request.getOccupationCode());
        // bkz. PROGRESS madde 135 BÖLÜM D ([TC-OZLUK-001] / [TC-BORDRO-012/013/014])
        employee.setCostCenterCode(request.getCostCenterCode() == null || request.getCostCenterCode().isBlank()
                ? null : request.getCostCenterCode().trim());
        employee.setMealAllowanceDaily(request.getMealAllowanceDaily() == null ? BigDecimal.ZERO : request.getMealAllowanceDaily());
        employee.setTransportAllowanceDaily(request.getTransportAllowanceDaily() == null ? BigDecimal.ZERO : request.getTransportAllowanceDaily());
        employee.setSgkIncentiveCode(request.getSgkIncentiveCode() == null || request.getSgkIncentiveCode().isBlank()
                ? null : request.getSgkIncentiveCode().trim());
        employee.setSgkExitCode(request.getSgkExitCode() == null || request.getSgkExitCode().isBlank()
                ? null : request.getSgkExitCode().trim());
        employee.setPrivatePensionRate(request.getPrivatePensionRate() == null ? BigDecimal.ZERO : request.getPrivatePensionRate());
        employee.setPhone(request.getPhone());
        employee.setEmail(request.getEmail());
    }

    /** bkz. GÖREV bölüm 1.B - eskiden {@code employeeRepository.findByCompanyId(companyId).
     * size() + 1L} ile üretiliyordu: (a) yarış durumuna açık (iki eşzamanlı "Sicil No boş"
     * create isteği aynı count'u okuyup AYNI numarayı üretebilirdi), (b) daha da önemlisi -
     * kullanıcı DAHA ÖNCE elle sıra-dışı bir Sicil No girmişse (örn. yalnızca 1 personel
     * varken "PER-000005" girilmesi), sıradaki OTOMATİK numara (count+1="PER-000002") o eski
     * ELLE girilen numarayla ASLA çakışmaz ama sonraki bir otomatik numara ("PER-000005"ya
     * ulaşınca) UNIQUE(company_id, employee_no) ihlaline (409 Conflict, GÖREV'in bahsettiği
     * gerçek bulgu) çarpabilirdi. Bu servis, {@link FiscalYearClosingService}/{@link
     * PayrollService}'in Yevmiye Fişi numaralandırmasında kullandığı AYNI atomik {@code
     * document_sequences} deseniyle (bkz. DocumentSequenceService - Postgres satır kilidi,
     * ASLA aynı değeri iki kez döndürmez) DEĞİŞTİRİLDİ - artık gerçek kayıt sayısından değil,
     * kendi bağımsız sayacından üretilir, dolayısıyla mevcut/elle girilmiş numaralarla ASLA
     * çakışmaz (ayrıca bkz. #create - elle girilen Sicil No da AYRICA benzersizlik kontrolünden
     * geçer). */
    private String nextEmployeeNo(Long companyId) {
        long sequence = documentSequenceService.next(companyId, "HR_EMPLOYEE_NO");
        return documentNumberingService.generate(companyId, "HR_EMPLOYEE_NO_FORMAT", "PER", sequence);
    }
}
