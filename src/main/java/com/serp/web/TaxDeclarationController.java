package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.TaxDeclarationService;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-VERGI-142/143]) - Ba/Bs + KDV1 + Muhtasar beyanname hazırlık ekranı. */
@RestController
@RequestMapping("/api/accounting/tax-declarations")
public class TaxDeclarationController {

    private final TaxDeclarationService service;

    public TaxDeclarationController(TaxDeclarationService service) {
        this.service = service;
    }

    @GetMapping("/ba-bs")
    public TaxDeclarationService.BaBsResult baBs(@RequestParam int year, @RequestParam int month) {
        return service.baBs(CurrentUser.get().companyId(), year, month);
    }

    @GetMapping("/kdv1")
    public TaxDeclarationService.KdvResult kdv1(@RequestParam int year, @RequestParam int month) {
        return service.kdv1(CurrentUser.get().companyId(), year, month);
    }

    @GetMapping("/muhtasar")
    public TaxDeclarationService.MuhtasarResult muhtasar(@RequestParam int year, @RequestParam int month) {
        return service.muhtasar(CurrentUser.get().companyId(), year, month);
    }
}
