package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SupplierAgingAnalysisService;
import com.serp.web.dto.report.AgingInvoiceDrilldownRowDto;
import com.serp.web.dto.report.SupplierAgingAnalysisResponseDto;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt - GÖREV "Rapor 1: Tedarikçi
 * Borç ve Yaşlandırma Raporu" (/purchases/reports/supplier-aging). */
@RestController
@RequestMapping("/api/reports/supplier-aging")
public class SupplierAgingAnalysisController {

    private final SupplierAgingAnalysisService service;

    public SupplierAgingAnalysisController(SupplierAgingAnalysisService service) {
        this.service = service;
    }

    @GetMapping
    public SupplierAgingAnalysisResponseDto analyze(
            @RequestParam(required = false) LocalDate baseDate,
            @RequestParam(required = false, defaultValue = "ALL") String paymentStatus,
            @RequestParam(required = false) List<Long> supplierGroupIds) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate asOf = baseDate == null ? LocalDate.now() : baseDate;
        Set<Long> groupIds = supplierGroupIds == null ? Set.of() : new HashSet<>(supplierGroupIds);
        return service.analyze(companyId, asOf, paymentStatus, groupIds);
    }

    @GetMapping("/suppliers/{supplierId}/drilldown")
    public List<AgingInvoiceDrilldownRowDto> drilldown(
            @PathVariable Long supplierId,
            @RequestParam(required = false) LocalDate baseDate,
            @RequestParam(required = false, defaultValue = "ALL") String bucket) {
        Long companyId = CurrentUser.get().companyId();
        LocalDate asOf = baseDate == null ? LocalDate.now() : baseDate;
        return service.drilldown(companyId, supplierId, asOf, bucket);
    }
}
