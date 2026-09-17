package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.repository.EmployeeAddressRepository;
import com.serp.repository.LeaveRequestRepository;
import com.serp.security.CurrentUser;
import com.serp.service.EmployeeAddressUpsertService;
import com.serp.service.EmployeeService;
import com.serp.web.dto.hr.EmployeeAddressDto;
import com.serp.web.dto.hr.EmployeeDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU" master
 * prompt bölüm 3.A (Personel Listesi / Özlük Yönetimi). bkz. "PERSONEL KARTLARI PAGE-BASED
 * REFACTORING & İKONİK EYLEM DÜĞMELERİ" master prompt bölüm 1/2 - Modal yerine tam sayfa form
 * (`/hr/operations/employees/create`/`:id/edit`), bu yüzden {@link #getById} (tekil personel +
 * adresler) VE create/update'in adresleri (`CustomerController#create`/`#update` ile AYNI
 * "kaydet, sonra o id ile upsert et" deseni) işlemesi eklendi. */
@RestController
@RequestMapping("/api/hr/employees")
public class EmployeeController {

    private final EmployeeService employeeService;
    private final LeaveRequestRepository leaveRequestRepository;
    private final EmployeeAddressRepository employeeAddressRepository;
    private final EmployeeAddressUpsertService employeeAddressUpsertService;

    public EmployeeController(
            EmployeeService employeeService,
            LeaveRequestRepository leaveRequestRepository,
            EmployeeAddressRepository employeeAddressRepository,
            EmployeeAddressUpsertService employeeAddressUpsertService) {
        this.employeeService = employeeService;
        this.leaveRequestRepository = leaveRequestRepository;
        this.employeeAddressRepository = employeeAddressRepository;
        this.employeeAddressUpsertService = employeeAddressUpsertService;
    }

    @GetMapping
    public List<EmployeeDto> list() {
        Long companyId = CurrentUser.get().companyId();
        List<Employee> employees = employeeService.list(companyId);
        LocalDate today = LocalDate.now();

        // bkz. GÖREV bölüm 3.A KPI "İzinli / Raporlu Personel" - N+1 önleyici, TÜM şirketin
        // ONAYLI izinlerini TEK sorguda çekip employeeId'ye göre gruplar.
        Map<Long, List<LeaveRequest>> approvedLeavesByEmployee = leaveRequestRepository.findByCompanyId(companyId).stream()
                .filter(lr -> lr.getStatus() == LeaveStatus.ONAYLANDI)
                .collect(Collectors.groupingBy(LeaveRequest::getEmployeeId));

        // bkz. sınıf yorumu - liste ekranı adresleri GÖSTERMEZ, N+1 sorgu YÜKÜ eklenmedi
        // (bkz. #toDto'nun `includeAddresses=false` çağrısı); yalnızca #getById bunu doldurur.
        return employees.stream()
                .map(e -> toDto(e, approvedLeavesByEmployee.getOrDefault(e.getId(), List.of()), today, false))
                .toList();
    }

    /** bkz. sınıf yorumu (madde 86) - tam sayfa Düzenle formu artık bu uçtan yükler. */
    @GetMapping("/{id}")
    public EmployeeDto getById(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Employee employee = employeeService.getById(companyId, id);
        return toDto(employee, List.of(), LocalDate.now(), true);
    }

    @PostMapping
    @Transactional
    public EmployeeDto create(@RequestBody EmployeeDto request) {
        Long companyId = CurrentUser.get().companyId();
        Employee created = employeeService.create(companyId, fromDto(request));
        employeeAddressUpsertService.upsert(companyId, created.getId(), request.getAddresses());
        return toDto(created, List.of(), LocalDate.now(), true);
    }

    @PutMapping("/{id}")
    @Transactional
    public EmployeeDto update(@PathVariable Long id, @RequestBody EmployeeDto request) {
        Long companyId = CurrentUser.get().companyId();
        Employee updated = employeeService.update(companyId, id, fromDto(request));
        employeeAddressUpsertService.upsert(companyId, updated.getId(), request.getAddresses());
        return toDto(updated, List.of(), LocalDate.now(), true);
    }

    /** bkz. GÖREV bölüm 3.A "İşten Çıkarma (Soft-Delete Guard)" - HİÇBİR DELETE endpoint'i
     * YOK, yalnızca bu (status değişikliği). bkz. "PERSONEL KARTLARI..." master prompt bölüm 4
     * (madde 86) - {@code reason} eklendi. */
    @PostMapping("/{id}/terminate")
    public EmployeeDto terminate(
            @PathVariable Long id, @RequestParam(required = false) LocalDate terminationDate, @RequestParam(required = false) String reason) {
        Long companyId = CurrentUser.get().companyId();
        Employee terminated = employeeService.terminate(companyId, id, terminationDate, reason);
        return toDto(terminated, List.of(), LocalDate.now(), false);
    }

    @PostMapping("/{id}/reactivate")
    public EmployeeDto reactivate(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Employee reactivated = employeeService.reactivate(companyId, id);
        return toDto(reactivated, List.of(), LocalDate.now(), false);
    }

    private EmployeeDto toDto(Employee e, List<LeaveRequest> approvedLeaves, LocalDate today, boolean includeAddresses) {
        EmployeeDto dto = new EmployeeDto();
        dto.setId(e.getId());
        dto.setEmployeeNo(e.getEmployeeNo());
        dto.setPersonnelNo(e.getPersonnelNo());
        dto.setFullName(e.getFullName());
        dto.setTckn(e.getTckn());
        dto.setIban(e.getIban());
        dto.setDepartment(e.getDepartment());
        dto.setJobTitle(e.getJobTitle());
        dto.setEmploymentType(e.getEmploymentType());
        dto.setHireDate(e.getHireDate());
        dto.setTerminationDate(e.getTerminationDate());
        dto.setTerminationReason(e.getTerminationReason());
        dto.setStatus(e.getStatus() == null ? null : e.getStatus().name());
        dto.setBaseNetSalary(e.getBaseNetSalary());
        dto.setSalaryType(e.getSalaryType());
        dto.setGrossSalary(e.getGrossSalary());
        dto.setDisabilityDegree(e.getDisabilityDegree());
        dto.setBesStatus(e.getBesStatus());
        dto.setSgkRegistrationNo(e.getSgkRegistrationNo());
        dto.setMaritalStatus(e.getMaritalStatus());
        dto.setChildCount(e.getChildCount());
        dto.setSpouseWorking(e.getSpouseWorking());
        dto.setBirthDate(e.getBirthDate());
        dto.setGender(e.getGender());
        dto.setOccupationCode(e.getOccupationCode());
        dto.setCostCenterCode(e.getCostCenterCode());
        dto.setMealAllowanceDaily(e.getMealAllowanceDaily());
        dto.setTransportAllowanceDaily(e.getTransportAllowanceDaily());
        dto.setSgkIncentiveCode(e.getSgkIncentiveCode());
        dto.setSgkExitCode(e.getSgkExitCode());
        dto.setPrivatePensionRate(e.getPrivatePensionRate());
        dto.setPhone(e.getPhone());
        dto.setEmail(e.getEmail());
        dto.setOnLeaveToday(approvedLeaves.stream().anyMatch(lr -> !lr.getStartDate().isAfter(today) && !lr.getEndDate().isBefore(today)));
        int entitlement = employeeService.annualLeaveEntitlementDays(e, today);
        java.math.BigDecimal usedThisYear = approvedLeaves.stream()
                .filter(lr -> "YILLIK".equals(lr.getLeaveType()) && lr.getStartDate().getYear() == today.getYear())
                .map(LeaveRequest::getNetDays)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        dto.setRemainingAnnualLeaveDays(java.math.BigDecimal.valueOf(entitlement).subtract(usedThisYear).intValue());
        if (includeAddresses && e.getId() != null) {
            dto.setAddresses(
                    employeeAddressRepository.findByCompanyIdAndEmployeeIdAndIsDeletedFalseOrderByIdAsc(e.getCompanyId(), e.getId()).stream()
                            .map(this::toAddressDto)
                            .toList());
        }
        return dto;
    }

    private EmployeeAddressDto toAddressDto(com.serp.domain.hr.EmployeeAddress a) {
        EmployeeAddressDto dto = new EmployeeAddressDto();
        dto.setId(a.getId());
        dto.setAddressType(a.getAddressType() == null ? null : a.getAddressType().name());
        dto.setCity(a.getCity());
        dto.setDistrict(a.getDistrict());
        dto.setFullAddress(a.getFullAddress());
        dto.setPhone(a.getPhone());
        dto.setIsDefault(a.getIsDefault());
        return dto;
    }

    private Employee fromDto(EmployeeDto dto) {
        Employee e = new Employee();
        e.setEmployeeNo(dto.getEmployeeNo());
        e.setPersonnelNo(dto.getPersonnelNo());
        e.setFullName(dto.getFullName());
        e.setTckn(dto.getTckn());
        e.setIban(dto.getIban());
        e.setDepartment(dto.getDepartment());
        e.setJobTitle(dto.getJobTitle());
        e.setEmploymentType(dto.getEmploymentType());
        e.setHireDate(dto.getHireDate());
        e.setStatus(dto.getStatus() == null ? EmployeeStatus.ACTIVE : EmployeeStatus.valueOf(dto.getStatus()));
        e.setBaseNetSalary(dto.getBaseNetSalary());
        e.setSalaryType(dto.getSalaryType());
        e.setGrossSalary(dto.getGrossSalary());
        e.setDisabilityDegree(dto.getDisabilityDegree());
        e.setBesStatus(dto.getBesStatus());
        e.setSgkRegistrationNo(dto.getSgkRegistrationNo());
        e.setMaritalStatus(dto.getMaritalStatus());
        e.setChildCount(dto.getChildCount());
        e.setSpouseWorking(dto.getSpouseWorking());
        e.setBirthDate(dto.getBirthDate());
        e.setGender(dto.getGender());
        e.setOccupationCode(dto.getOccupationCode());
        e.setCostCenterCode(dto.getCostCenterCode());
        e.setMealAllowanceDaily(dto.getMealAllowanceDaily());
        e.setTransportAllowanceDaily(dto.getTransportAllowanceDaily());
        e.setSgkIncentiveCode(dto.getSgkIncentiveCode());
        e.setSgkExitCode(dto.getSgkExitCode());
        e.setPrivatePensionRate(dto.getPrivatePensionRate());
        e.setPhone(dto.getPhone());
        e.setEmail(dto.getEmail());
        return e;
    }
}
