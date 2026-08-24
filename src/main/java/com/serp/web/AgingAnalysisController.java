package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.AgingAnalysisService;
import com.serp.web.dto.report.AgingAnalysisResponseDto;
import com.serp.web.dto.report.AgingInvoiceDrilldownRowDto;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. PROGRESS.md madde 69 - GÖREV "Rapor 2 - Müşteri Alacak ve Yaşlandırma Raporu"
 * (/reports/aging-analysis). */
@RestController
@RequestMapping("/api/reports/aging-analysis")
public class AgingAnalysisController {

    private final AgingAnalysisService service;

    public AgingAnalysisController(AgingAnalysisService service) {
        this.service = service;
    }

    @GetMapping
    public AgingAnalysisResponseDto analyze(
            @RequestParam(required = false) LocalDate baseDate,
            @RequestParam(required = false, defaultValue = "false") boolean onlyWithBalance,
            @RequestParam(required = false, defaultValue = "false") boolean onlyOverdue,
            @RequestParam(required = false) String salesmanCode,
            @RequestParam(required = false) List<Long> customerGroupIds) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate asOf = baseDate == null ? LocalDate.now() : baseDate;
        Set<Long> groupIds = customerGroupIds == null ? Set.of() : new HashSet<>(customerGroupIds);
        return service.analyze(companyId, asOf, onlyWithBalance, onlyOverdue, salesmanCode, groupIds);
    }

    @GetMapping("/customers/{customerId}/drilldown")
    public List<AgingInvoiceDrilldownRowDto> drilldown(
            @PathVariable Long customerId,
            @RequestParam(required = false) LocalDate baseDate,
            @RequestParam(required = false, defaultValue = "ALL") String bucket) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate asOf = baseDate == null ? LocalDate.now() : baseDate;
        return service.drilldown(companyId, customerId, asOf, bucket);
    }
}
