package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.SeveranceCalculation;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.SgkAbsenceReasonRepository;
import com.serp.security.CurrentUser;
import com.serp.service.SeveranceService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-017], [TC-BORDRO-011]) - Kıdem/İhbar Tazminatı
 * Hesaplama ekranı + SGK eksik gün neden kodları referansı. */
@RestController
@RequestMapping("/api/hr")
public class SeveranceController {

    private final SeveranceService severanceService;
    private final EmployeeRepository employeeRepository;
    private final SgkAbsenceReasonRepository sgkAbsenceReasonRepository;

    public SeveranceController(SeveranceService severanceService, EmployeeRepository employeeRepository,
            SgkAbsenceReasonRepository sgkAbsenceReasonRepository) {
        this.severanceService = severanceService;
        this.employeeRepository = employeeRepository;
        this.sgkAbsenceReasonRepository = sgkAbsenceReasonRepository;
    }

    @GetMapping("/severance")
    public List<Map<String, Object>> list() {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, String> names = employeeRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Employee::getId, Employee::getFullName));
        return severanceService.list(companyId).stream().map(s -> withEmployeeName(s, names)).toList();
    }

    @PostMapping("/severance/calculate")
    public SeveranceCalculation calculate(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        SeveranceService.Request req = new SeveranceService.Request(
                asLong(body.get("employeeId")),
                body.get("exitDate") == null ? null : LocalDate.parse(String.valueOf(body.get("exitDate"))),
                body.get("exitReason") == null ? null : String.valueOf(body.get("exitReason")),
                body.get("grossWageBase") == null ? null : new BigDecimal(String.valueOf(body.get("grossWageBase"))),
                body.get("includeSeverance") == null || Boolean.parseBoolean(String.valueOf(body.get("includeSeverance"))),
                body.get("includeNotice") != null && Boolean.parseBoolean(String.valueOf(body.get("includeNotice"))),
                body.get("unusedLeaveDays") == null ? 0 : Integer.parseInt(String.valueOf(body.get("unusedLeaveDays"))));
        return severanceService.calculate(companyId, userId, req);
    }

    @PostMapping("/severance/{id}/post")
    public SeveranceCalculation post(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        Long userId = CurrentUser.get().userId();
        return severanceService.post(companyId, userId, id);
    }

    @GetMapping("/sgk-absence-reasons")
    public List<Map<String, Object>> absenceReasons() {
        Long companyId = CurrentUser.get().companyId();
        return sgkAbsenceReasonRepository.findByCompanyIdOrderByCodeAsc(companyId).stream()
                .map(r -> Map.<String, Object>of("code", r.getCode(), "name", r.getName(), "active", r.getIsActive()))
                .toList();
    }

    private static Map<String, Object> withEmployeeName(SeveranceCalculation s, Map<Long, String> names) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", s.getId());
        m.put("employeeId", s.getEmployeeId());
        m.put("employeeName", names.getOrDefault(s.getEmployeeId(), "#" + s.getEmployeeId()));
        m.put("calcDate", s.getCalcDate());
        m.put("hireDate", s.getHireDate());
        m.put("exitDate", s.getExitDate());
        m.put("exitReason", s.getExitReason());
        m.put("serviceYears", s.getServiceYears());
        m.put("serviceMonths", s.getServiceMonths());
        m.put("serviceDays", s.getServiceDays());
        m.put("grossWageBase", s.getGrossWageBase());
        m.put("dailyWage", s.getDailyWage());
        m.put("severanceCeiling", s.getSeveranceCeiling());
        m.put("severanceGross", s.getSeveranceGross());
        m.put("severanceStampTax", s.getSeveranceStampTax());
        m.put("severanceNet", s.getSeveranceNet());
        m.put("noticeWeeks", s.getNoticeWeeks());
        m.put("noticeGross", s.getNoticeGross());
        m.put("noticeIncomeTax", s.getNoticeIncomeTax());
        m.put("noticeStampTax", s.getNoticeStampTax());
        m.put("noticeNet", s.getNoticeNet());
        m.put("unusedLeaveDays", s.getUnusedLeaveDays());
        m.put("unusedLeaveGross", s.getUnusedLeaveGross());
        m.put("unusedLeaveNet", s.getUnusedLeaveNet());
        m.put("totalNet", s.getTotalNet());
        m.put("status", s.getStatus());
        m.put("postedJournalEntryId", s.getPostedJournalEntryId());
        return m;
    }

    private static Long asLong(Object o) {
        return o == null ? null : Long.valueOf(String.valueOf(o).replaceAll("\\..*$", ""));
    }
}
