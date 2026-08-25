package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.EmploymentType;
import com.serp.domain.hr.LeaveRequest;
import com.serp.domain.hr.LeaveStatus;
import com.serp.domain.hr.LeaveType;
import com.serp.repository.LeaveRequestRepository;
import com.serp.security.CurrentUser;
import com.serp.service.EmployeeService;
import com.serp.web.dto.hr.EmployeeDto;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.web.bind.annotation.*;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU" master
 * prompt bölüm 3.A (Personel Listesi / Özlük Yönetimi). */
@RestController
@RequestMapping("/api/hr/employees")
public class EmployeeController {

    private final EmployeeService employeeService;
    private final LeaveRequestRepository leaveRequestRepository;

    public EmployeeController(EmployeeService employeeService, LeaveRequestRepository leaveRequestRepository) {
        this.employeeService = employeeService;
        this.leaveRequestRepository = leaveRequestRepository;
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

        return employees.stream()
                .map(e -> toDto(e, approvedLeavesByEmployee.getOrDefault(e.getId(), List.of()), today))
                .toList();
    }

    @PostMapping
    public EmployeeDto create(@RequestBody EmployeeDto request) {
        Long companyId = CurrentUser.get().companyId();
        Employee created = employeeService.create(companyId, fromDto(request));
        return toDto(created, List.of(), LocalDate.now());
    }

    @PutMapping("/{id}")
    public EmployeeDto update(@PathVariable Long id, @RequestBody EmployeeDto request) {
        Long companyId = CurrentUser.get().companyId();
        Employee updated = employeeService.update(companyId, id, fromDto(request));
        return toDto(updated, List.of(), LocalDate.now());
    }

    /** bkz. GÖREV bölüm 3.A "İşten Çıkarma (Soft-Delete Guard)" - HİÇBİR DELETE endpoint'i
     * YOK, yalnızca bu (status değişikliği). */
    @PostMapping("/{id}/terminate")
    public EmployeeDto terminate(@PathVariable Long id, @RequestParam(required = false) LocalDate terminationDate) {
        Long companyId = CurrentUser.get().companyId();
        Employee terminated = employeeService.terminate(companyId, id, terminationDate);
        return toDto(terminated, List.of(), LocalDate.now());
    }

    @PostMapping("/{id}/reactivate")
    public EmployeeDto reactivate(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Employee reactivated = employeeService.reactivate(companyId, id);
        return toDto(reactivated, List.of(), LocalDate.now());
    }

    private EmployeeDto toDto(Employee e, List<LeaveRequest> approvedLeaves, LocalDate today) {
        EmployeeDto dto = new EmployeeDto();
        dto.setId(e.getId());
        dto.setEmployeeNo(e.getEmployeeNo());
        dto.setFullName(e.getFullName());
        dto.setTckn(e.getTckn());
        dto.setIban(e.getIban());
        dto.setDepartment(e.getDepartment());
        dto.setJobTitle(e.getJobTitle());
        dto.setEmploymentType(e.getEmploymentType() == null ? null : e.getEmploymentType().name());
        dto.setHireDate(e.getHireDate());
        dto.setTerminationDate(e.getTerminationDate());
        dto.setStatus(e.getStatus() == null ? null : e.getStatus().name());
        dto.setBaseNetSalary(e.getBaseNetSalary());
        dto.setPhone(e.getPhone());
        dto.setEmail(e.getEmail());
        dto.setOnLeaveToday(approvedLeaves.stream().anyMatch(lr -> !lr.getStartDate().isAfter(today) && !lr.getEndDate().isBefore(today)));
        int entitlement = employeeService.annualLeaveEntitlementDays(e, today);
        java.math.BigDecimal usedThisYear = approvedLeaves.stream()
                .filter(lr -> lr.getLeaveType() == LeaveType.YILLIK && lr.getStartDate().getYear() == today.getYear())
                .map(LeaveRequest::getNetDays)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        dto.setRemainingAnnualLeaveDays(java.math.BigDecimal.valueOf(entitlement).subtract(usedThisYear).intValue());
        return dto;
    }

    private Employee fromDto(EmployeeDto dto) {
        Employee e = new Employee();
        e.setEmployeeNo(dto.getEmployeeNo());
        e.setFullName(dto.getFullName());
        e.setTckn(dto.getTckn());
        e.setIban(dto.getIban());
        e.setDepartment(dto.getDepartment());
        e.setJobTitle(dto.getJobTitle());
        e.setEmploymentType(dto.getEmploymentType() == null ? null : EmploymentType.valueOf(dto.getEmploymentType()));
        e.setHireDate(dto.getHireDate());
        e.setStatus(dto.getStatus() == null ? EmployeeStatus.ACTIVE : EmployeeStatus.valueOf(dto.getStatus()));
        e.setBaseNetSalary(dto.getBaseNetSalary());
        e.setPhone(dto.getPhone());
        e.setEmail(dto.getEmail());
        return e;
    }
}
