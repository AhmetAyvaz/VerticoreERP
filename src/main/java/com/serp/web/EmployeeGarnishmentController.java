package com.serp.web;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeGarnishment;
import com.serp.repository.EmployeeGarnishmentRepository;
import com.serp.repository.EmployeeRepository;
import com.serp.security.CurrentUser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 133 FAZ B ([TC-BORDRO-008]) - çalışan icra/nafaka dosyaları (İİK 83
 * 1/4 sınır + nafaka önceliği bordroda uygulanır). */
@RestController
@RequestMapping("/api/hr/garnishments")
public class EmployeeGarnishmentController {

    private final EmployeeGarnishmentRepository repository;
    private final EmployeeRepository employeeRepository;

    public EmployeeGarnishmentController(EmployeeGarnishmentRepository repository, EmployeeRepository employeeRepository) {
        this.repository = repository;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) Long employeeId) {
        Long companyId = CurrentUser.get().companyId();
        Map<Long, String> names = employeeRepository.findByCompanyId(companyId).stream()
                .collect(java.util.stream.Collectors.toMap(Employee::getId, Employee::getFullName));
        List<EmployeeGarnishment> rows = employeeId != null
                ? repository.findByCompanyIdAndEmployeeIdOrderByPriorityAscIdAsc(companyId, employeeId)
                : repository.findByCompanyIdOrderByEmployeeIdAscPriorityAsc(companyId);
        return rows.stream().map(g -> view(g, names)).toList();
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, Object> b) {
        return save(new EmployeeGarnishment(), b);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        EmployeeGarnishment g = repository.findById(id).filter(x -> companyId.equals(x.getCompanyId()))
                .orElseThrow(() -> new IllegalArgumentException("İcra dosyası bulunamadı: id=" + id));
        return save(g, b);
    }

    private Map<String, Object> save(EmployeeGarnishment g, Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        g.setCompanyId(companyId);
        g.setEmployeeId(Long.valueOf(String.valueOf(b.get("employeeId"))));
        g.setFileNo(String.valueOf(b.get("fileNo")));
        g.setExecutionOffice(str(b, "executionOffice"));
        g.setCreditor(str(b, "creditor"));
        g.setType("NAFAKA".equalsIgnoreCase(String.valueOf(b.get("type"))) ? "NAFAKA" : "DIGER");
        g.setTotalAmount(dec(b, "totalAmount"));
        g.setMonthlyAmount(dec(b, "monthlyAmount"));
        if (g.getId() == null && (g.getRemainingAmount() == null || g.getRemainingAmount().signum() == 0)) {
            g.setRemainingAmount(g.getTotalAmount());
        }
        if (b.get("remainingAmount") != null) {
            g.setRemainingAmount(dec(b, "remainingAmount"));
        }
        g.setPriority(b.get("priority") == null ? 100 : Integer.parseInt(String.valueOf(b.get("priority"))));
        g.setStatus(b.get("status") == null ? "ACTIVE" : String.valueOf(b.get("status")));
        g.setStartDate(b.get("startDate") == null ? null : LocalDate.parse(String.valueOf(b.get("startDate"))));
        return view(repository.save(g), Map.of());
    }

    private static Map<String, Object> view(EmployeeGarnishment g, Map<Long, String> names) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", g.getId());
        m.put("employeeId", g.getEmployeeId());
        m.put("employeeName", names.getOrDefault(g.getEmployeeId(), "#" + g.getEmployeeId()));
        m.put("fileNo", g.getFileNo());
        m.put("executionOffice", g.getExecutionOffice());
        m.put("creditor", g.getCreditor());
        m.put("type", g.getType());
        m.put("totalAmount", g.getTotalAmount());
        m.put("monthlyAmount", g.getMonthlyAmount());
        m.put("remainingAmount", g.getRemainingAmount());
        m.put("priority", g.getPriority());
        m.put("status", g.getStatus());
        m.put("startDate", g.getStartDate());
        return m;
    }

    private static String str(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v == null || String.valueOf(v).isBlank() ? null : String.valueOf(v).trim();
    }

    private static BigDecimal dec(Map<String, Object> b, String k) {
        Object v = b.get(k);
        return v == null || String.valueOf(v).isBlank() ? BigDecimal.ZERO : new BigDecimal(String.valueOf(v));
    }
}
