package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.security.CurrentUser;
import com.serp.service.PayrollService;
import com.serp.web.dto.hr.PayrollLineDto;
import com.serp.web.dto.hr.PayrollPeriodDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş
 * Tahakkuk Listesi). */
@RestController
@RequestMapping("/api/hr/payroll")
public class PayrollController {

    private final PayrollService payrollService;
    private final PayrollLineRepository payrollLineRepository;
    private final EmployeeRepository employeeRepository;

    public PayrollController(PayrollService payrollService, PayrollLineRepository payrollLineRepository, EmployeeRepository employeeRepository) {
        this.payrollService = payrollService;
        this.payrollLineRepository = payrollLineRepository;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping("/periods")
    public List<PayrollPeriodDto> listPeriods() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, Employee> employeesById = employeeLookup(companyId);
        return payrollService.listPeriods(companyId).stream().map(p -> toDto(p, employeesById)).toList();
    }

    /** bkz. GÖREV bölüm 3.C - dönem yoksa oluşturur, varsa (DRAFT ise) satırları YENİDEN
     * hesaplar (idempotent "Getir"). */
    @PostMapping("/periods/generate")
    public PayrollPeriodDto generatePeriod(@RequestParam int year, @RequestParam int month) {
        Long companyId = CurrentUser.get().companyId();
        PayrollPeriod period = payrollService.generatePeriod(companyId, year, month);
        return toDto(period, employeeLookup(companyId));
    }

    @PutMapping("/lines/{id}")
    public PayrollLineDto updateLine(@PathVariable Long id, @RequestBody Map<String, BigDecimal> request) {
        Long companyId = CurrentUser.get().companyId();
        PayrollLine line = payrollService.updateLine(companyId, id, request.get("overtimeBonus"), request.get("advanceDeduction"));
        return toLineDto(line, employeeLookup(companyId));
    }

    /** bkz. GÖREV bölüm 3.C "[⚡ Finansa Tahakkuk Ettir] Buton Mimarisi". */
    @PostMapping("/periods/{id}/post-to-finance")
    public PayrollPeriodDto postToFinance(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        PayrollPeriod period = payrollService.postToFinance(companyId, id, userId);
        return toDto(period, employeeLookup(companyId));
    }

    private Map<Long, Employee> employeeLookup(Long companyId) {
        return employeeRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Employee::getId, e -> e));
    }

    private PayrollPeriodDto toDto(PayrollPeriod p, Map<Long, Employee> employeesById) {
        PayrollPeriodDto dto = new PayrollPeriodDto();
        dto.setId(p.getId());
        dto.setPeriodYear(p.getPeriodYear());
        dto.setPeriodMonth(p.getPeriodMonth());
        dto.setStatus(p.getStatus() == null ? null : p.getStatus().name());
        dto.setPostedJournalEntryId(p.getPostedJournalEntryId());
        dto.setPostedAt(p.getPostedAt());
        dto.setLines(payrollLineRepository.findByPayrollPeriodId(p.getId()).stream().map(l -> toLineDto(l, employeesById)).toList());
        return dto;
    }

    private PayrollLineDto toLineDto(PayrollLine l, Map<Long, Employee> employeesById) {
        PayrollLineDto dto = new PayrollLineDto();
        dto.setId(l.getId());
        dto.setPayrollPeriodId(l.getPayrollPeriodId());
        dto.setEmployeeId(l.getEmployeeId());
        Employee employee = employeesById.get(l.getEmployeeId());
        dto.setEmployeeName(employee == null ? "#" + l.getEmployeeId() : employee.getFullName());
        dto.setDepartment(employee == null ? null : employee.getDepartment());
        dto.setIban(employee == null ? null : employee.getIban());
        dto.setNetSalary(l.getNetSalary());
        dto.setOvertimeBonus(l.getOvertimeBonus());
        dto.setSgkEmployer(l.getSgkEmployer());
        dto.setTaxWithholding(l.getTaxWithholding());
        dto.setAdvanceDeduction(l.getAdvanceDeduction());
        dto.setMissingDayDeduction(l.getMissingDayDeduction());
        dto.setNetPayable(l.getNetPayable());
        dto.setEmployerCost(l.getEmployerCost());
        return dto;
    }
}
