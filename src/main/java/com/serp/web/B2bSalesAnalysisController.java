package com.serp.web;

import com.serp.repository.CustomerRepository;
import com.serp.security.CurrentUser;
import com.serp.service.B2bSalesAnalysisService;
import com.serp.web.dto.report.B2bCustomerDrillDownDto;
import com.serp.web.dto.report.B2bCustomerInvoiceRowDto;
import com.serp.web.dto.report.B2bSalesAnalysisResponseDto;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. PROGRESS.md madde 69 - GÖREV "Rapor 1 - Müşteri Bazlı Satış Analizi (B2B)"
 * (/reports/b2b-sales-analysis). Eski "/sales/reports" (SalesReportController) YERİNE geçer -
 * bu dosya onun tam bir yerine geçenidir (o dosya silindi).
 */
@RestController
@RequestMapping("/api/reports/b2b-sales-analysis")
public class B2bSalesAnalysisController {

    private final B2bSalesAnalysisService service;
    private final CustomerRepository customerRepository;

    public B2bSalesAnalysisController(B2bSalesAnalysisService service, CustomerRepository customerRepository) {
        this.service = service;
        this.customerRepository = customerRepository;
    }

    @GetMapping
    public B2bSalesAnalysisResponseDto analyze(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(required = false) List<Long> customerGroupIds,
            @RequestParam(required = false) String salesmanCode,
            @RequestParam(required = false, defaultValue = "TRY") String currency,
            @RequestParam(required = false, defaultValue = "ALL") String invoiceType,
            @RequestParam(required = false, defaultValue = "netAmount") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String sortDir,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        Long companyId = CurrentUser.get().companyId();
        Set<Long> groupIds = customerGroupIds == null ? Set.of() : new HashSet<>(customerGroupIds);
        return service.analyze(
                companyId, from, to, groupIds, salesmanCode, currency, invoiceType, sortBy, sortDir, page, size);
    }

    @GetMapping("/customers/{customerId}/invoices")
    public List<B2bCustomerInvoiceRowDto> customerInvoices(
            @PathVariable Long customerId,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(required = false, defaultValue = "TRY") String currency) {
        Long companyId = CurrentUser.get().companyId();
        return service.customerInvoices(companyId, customerId, from, to, currency);
    }

    @GetMapping("/customers/{customerId}/drilldown")
    public B2bCustomerDrillDownDto drilldown(
            @PathVariable Long customerId,
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(required = false, defaultValue = "TRY") String currency) {
        return service.customerDrillDown(CurrentUser.get().companyId(), customerId, from, to, currency);
    }

    @GetMapping("/salesmen")
    public List<String> salesmen() {
        Long companyId = CurrentUser.get().companyId();
        return customerRepository.findDistinctSalesmanCodes(companyId);
    }
}
