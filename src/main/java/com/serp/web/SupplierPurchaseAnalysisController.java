package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SupplierPurchaseAnalysisService;
import com.serp.web.dto.report.SupplierPurchaseAnalysisResponseDto;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. "PURCHASING MODULE REPORTING EXTENSION" master prompt - GÖREV "Rapor 2: Tedarikçi
 * Bazlı Satın Alma ve Ürün Analiz Raporu" (/purchases/reports/supplier-purchase-analysis). */
@RestController
@RequestMapping("/api/reports/supplier-purchase-analysis")
public class SupplierPurchaseAnalysisController {

    private final SupplierPurchaseAnalysisService service;

    public SupplierPurchaseAnalysisController(SupplierPurchaseAnalysisService service) {
        this.service = service;
    }

    @GetMapping
    public SupplierPurchaseAnalysisResponseDto analyze(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(required = false) List<Long> supplierGroupIds,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false, defaultValue = "TRY") String currency,
            @RequestParam(required = false, defaultValue = "netAmount") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String sortDir) {
        Long companyId = CurrentUser.get().companyId();
        Set<Long> groupIds = supplierGroupIds == null ? Set.of() : new HashSet<>(supplierGroupIds);
        return service.analyze(companyId, from, to, groupIds, categoryId, currency, sortBy, sortDir);
    }
}
