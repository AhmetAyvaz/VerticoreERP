package com.serp.web;

import com.serp.domain.accounting.PeriodEndClosing;
import com.serp.security.CurrentUser;
import com.serp.service.PeriodEndClosingService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-005]) - Dönem Sonu Maliyet Aktarımı ve 7/A → 7/B
 * kapatma ekranı. */
@RestController
@RequestMapping("/api/accounting/period-end")
public class PeriodEndClosingController {

    private final PeriodEndClosingService service;

    public PeriodEndClosingController(PeriodEndClosingService service) {
        this.service = service;
    }

    @GetMapping("/runs")
    public List<Map<String, Object>> runs() {
        Long companyId = CurrentUser.get().companyId();
        return service.list(companyId).stream().map(PeriodEndClosingController::view).toList();
    }

    @GetMapping("/reflection-preview")
    public Map<String, Object> reflectionPreview(@RequestParam int year, @RequestParam int month) {
        Long companyId = CurrentUser.get().companyId();
        var by = service.reflectionPreview(companyId, year, month);
        return Map.of("byAccount", by, "total",
                by.values().stream().reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
    }

    @PostMapping("/reflect")
    public Map<String, Object> reflect(@RequestBody Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        return view(service.reflect(companyId, i(b, "year"), i(b, "month"), CurrentUser.get().userId()));
    }

    @PostMapping("/transfer-result")
    public Map<String, Object> transferResult(@RequestBody Map<String, Object> b) {
        Long companyId = CurrentUser.get().companyId();
        return view(service.transferResult(companyId, i(b, "year"), i(b, "month"), CurrentUser.get().userId()));
    }

    @PostMapping("/runs/{id}/reverse")
    public Map<String, Object> reverse(@PathVariable Long id) {
        Long companyId = CurrentUser.get().companyId();
        return view(service.reverse(companyId, id, CurrentUser.get().userId()));
    }

    private static int i(Map<String, Object> b, String k) {
        return Integer.parseInt(String.valueOf(b.get(k)));
    }

    private static Map<String, Object> view(PeriodEndClosing c) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", c.getId());
        m.put("periodYear", c.getPeriodYear());
        m.put("periodMonth", c.getPeriodMonth());
        m.put("kind", c.getKind());
        m.put("status", c.getStatus());
        m.put("journalEntryId", c.getJournalEntryId());
        m.put("reversalEntryId", c.getReversalEntryId());
        m.put("totalAmount", c.getTotalAmount());
        return m;
    }
}
