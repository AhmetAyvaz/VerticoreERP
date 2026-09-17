package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.PayrollItemDefinition;
import com.serp.domain.hr.PayrollLine;
import com.serp.domain.hr.PayrollLineItem;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.PayrollItemDefinitionRepository;
import com.serp.repository.PayrollLineItemRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.security.CurrentUser;
import com.serp.service.PayrollService;
import com.serp.web.dto.hr.PayrollLineDto;
import com.serp.web.dto.hr.PayrollLineItemDto;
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
    private final PayrollLineItemRepository payrollLineItemRepository;
    private final PayrollItemDefinitionRepository payrollItemDefinitionRepository;

    public PayrollController(
            PayrollService payrollService,
            PayrollLineRepository payrollLineRepository,
            EmployeeRepository employeeRepository,
            PayrollLineItemRepository payrollLineItemRepository,
            PayrollItemDefinitionRepository payrollItemDefinitionRepository) {
        this.payrollService = payrollService;
        this.payrollLineRepository = payrollLineRepository;
        this.employeeRepository = employeeRepository;
        this.payrollLineItemRepository = payrollLineItemRepository;
        this.payrollItemDefinitionRepository = payrollItemDefinitionRepository;
    }

    @GetMapping("/periods")
    public List<PayrollPeriodDto> listPeriods() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, Employee> employeesById = employeeLookup(companyId);
        return payrollService.listPeriods(companyId).stream().map(p -> toDto(p, employeesById)).toList();
    }

    /** bkz. UI Standardizasyon turu (İK modülü Faz 1) - "Bordro Dönemleri" liste + "Dönem
     * Detayı" sayfa bölünmesi (EmployeeController#getById İLE AYNI desen) - detay sayfası artık
     * TÜM dönemleri (ve satırlarını) çekmek yerine TEK dönemi yükler. */
    @GetMapping("/periods/{id}")
    public PayrollPeriodDto getPeriod(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        PayrollPeriod period = payrollService.getPeriod(companyId, id);
        return toDto(period, employeeLookup(companyId));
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
    public PayrollLineDto updateLine(@PathVariable Long id, @RequestBody Map<String, Object> request) {
        Long companyId = CurrentUser.get().companyId();
        Map<String, BigDecimal> nums = new java.util.HashMap<>();
        for (Map.Entry<String, Object> e : request.entrySet()) {
            if (e.getValue() != null && !(e.getValue() instanceof String s && s.isBlank()) && !"missingDayReasonCode".equals(e.getKey())) {
                nums.put(e.getKey(), new java.math.BigDecimal(String.valueOf(e.getValue())));
            }
        }
        String reason = request.get("missingDayReasonCode") == null ? null : String.valueOf(request.get("missingDayReasonCode"));
        PayrollLine line = payrollService.updateLine(companyId, id, nums, reason);
        return toLineDto(line, employeeLookup(companyId));
    }

    /** bkz. PROGRESS madde 237 FAZ 3 - satır-detay modalındaki "Kalem Ekle". */
    @PostMapping("/lines/{id}/items")
    public PayrollLineDto addLineItem(@PathVariable Long id, @RequestBody Map<String, Object> request) {
        Long companyId = CurrentUser.get().companyId();
        Long itemDefinitionId = Long.valueOf(String.valueOf(request.get("itemDefinitionId")));
        BigDecimal amount = new BigDecimal(String.valueOf(request.get("amount")));
        Object noteRaw = request.get("note");
        String note = noteRaw == null || String.valueOf(noteRaw).isBlank() ? null : String.valueOf(noteRaw);
        PayrollLine line = payrollService.addLineItem(companyId, id, itemDefinitionId, amount, note);
        return toLineDto(line, employeeLookup(companyId));
    }

    @DeleteMapping("/line-items/{id}")
    public PayrollLineDto removeLineItem(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        PayrollLine line = payrollService.removeLineItem(companyId, id);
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
        dto.setGrossSalary(l.getGrossSalary());
        dto.setSgkEmployee(l.getSgkEmployee());
        dto.setUnemploymentEmployee(l.getUnemploymentEmployee());
        dto.setUnemploymentEmployer(l.getUnemploymentEmployer());
        dto.setIncomeTaxBase(l.getIncomeTaxBase());
        dto.setIncomeTaxBaseCumulative(l.getIncomeTaxBaseCumulative());
        dto.setIncomeTax(l.getIncomeTax());
        dto.setStampTax(l.getStampTax());
        dto.setMinwageIncomeTaxExemption(l.getMinwageIncomeTaxExemption());
        dto.setMinwageStampTaxExemption(l.getMinwageStampTaxExemption());
        dto.setDisabilityDeduction(l.getDisabilityDeduction());
        dto.setBesDeduction(l.getBesDeduction());
        dto.setGarnishmentDeduction(l.getGarnishmentDeduction());
        dto.setPrivateInsuranceDeduction(l.getPrivateInsuranceDeduction());
        dto.setBonus(l.getBonus());
        dto.setWorkedDays(l.getWorkedDays());
        dto.setMissingDays(l.getMissingDays());
        dto.setMissingDayReasonCode(l.getMissingDayReasonCode());
        dto.setOvertime50Hours(l.getOvertime50Hours());
        dto.setOvertime100Hours(l.getOvertime100Hours());
        dto.setOvertimeAmount(l.getOvertimeAmount());
        dto.setMealAllowance(l.getMealAllowance());
        dto.setTransportAllowance(l.getTransportAllowance());
        dto.setSgkIncentiveAmount(l.getSgkIncentiveAmount());
        dto.setItems(l.getId() == null ? List.of()
                : payrollLineItemRepository.findByPayrollLineId(l.getId()).stream().map(this::toLineItemDto).toList());
        return dto;
    }

    private PayrollLineItemDto toLineItemDto(PayrollLineItem li) {
        PayrollLineItemDto dto = new PayrollLineItemDto();
        dto.setId(li.getId());
        dto.setPayrollLineId(li.getPayrollLineId());
        dto.setItemDefinitionId(li.getItemDefinitionId());
        PayrollItemDefinition def = payrollItemDefinitionRepository.findById(li.getItemDefinitionId()).orElse(null);
        dto.setItemDefinitionName(def == null ? "#" + li.getItemDefinitionId() : def.getName());
        dto.setItemType(def == null ? null : def.getItemType());
        dto.setAmount(li.getAmount());
        dto.setTaxableAmount(li.getTaxableAmount());
        dto.setExemptAmount(li.getExemptAmount());
        dto.setNote(li.getNote());
        return dto;
    }
}
