package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.TaxDeclarationService;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-VERGI-142/143]) - Ba/Bs + KDV1 + Muhtasar beyanname hazırlık ekranı. */
@RestController
@RequestMapping("/api/accounting/tax-declarations")
public class TaxDeclarationController {

    private final TaxDeclarationService service;
    private final com.serp.service.VatSettlementService vatSettlementService;

    public TaxDeclarationController(TaxDeclarationService service, com.serp.service.VatSettlementService vatSettlementService) {
        this.service = service;
        this.vatSettlementService = vatSettlementService;
    }

    @GetMapping("/ba-bs")
    public TaxDeclarationService.BaBsResult baBs(@RequestParam int year, @RequestParam int month) {
        return service.baBs(CurrentUser.get().companyId(), year, month);
    }

    @GetMapping("/kdv1")
    public TaxDeclarationService.KdvResult kdv1(@RequestParam int year, @RequestParam int month) {
        return service.kdv1(CurrentUser.get().companyId(), year, month);
    }

    /** Ay sonu KDV mahsubu: 391/191 kapanır, fark 360.02 veya 190.01'e alınır. */
    @PostMapping("/kdv1/settle")
    public java.util.Map<String, Object> settleKdv(@RequestParam int year, @RequestParam int month) {
        var entry = vatSettlementService.settle(CurrentUser.get().companyId(), year, month, CurrentUser.get().userId());
        return java.util.Map.of("journalEntryNumber", String.valueOf(entry.getEntryNumber()));
    }

    @GetMapping("/muhtasar")
    public TaxDeclarationService.MuhtasarResult muhtasar(@RequestParam int year, @RequestParam int month) {
        return service.muhtasar(CurrentUser.get().companyId(), year, month);
    }
}
