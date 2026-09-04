package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.PeriodEndBulkInvoiceService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/**
 * bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-020]) - Dönem Sonu Toplu Faturalama sihirbazı.
 */
@RestController
@RequestMapping("/api/sales/bulk-invoicing")
public class PeriodEndBulkInvoiceController {

    private final PeriodEndBulkInvoiceService service;

    public PeriodEndBulkInvoiceController(PeriodEndBulkInvoiceService service) {
        this.service = service;
    }

    @GetMapping("/preview")
    public List<PeriodEndBulkInvoiceService.GroupPreview> preview(
            @RequestParam String from, @RequestParam String to) {
        return service.preview(CurrentUser.get().companyId(), LocalDate.parse(from), LocalDate.parse(to));
    }

    public record RunRequest(String from, String to, String invoiceDate,
            List<PeriodEndBulkInvoiceService.GroupSelector> groups) {}

    @PostMapping("/run")
    public List<PeriodEndBulkInvoiceService.ResultRow> run(@RequestBody RunRequest req) {
        LocalDate inv = req.invoiceDate() == null || req.invoiceDate().isBlank()
                ? LocalDate.now() : LocalDate.parse(req.invoiceDate());
        return service.run(CurrentUser.get().companyId(), LocalDate.parse(req.from()), LocalDate.parse(req.to()),
                inv, req.groups());
    }
}
