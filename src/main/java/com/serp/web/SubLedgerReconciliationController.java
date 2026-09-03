package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.SubLedgerReconciliationService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-009]) - Alt Defter ↔ Mizan Mutabakatı ekranı. */
@RestController
@RequestMapping("/api/accounting/sub-ledger-reconciliation")
public class SubLedgerReconciliationController {

    private final SubLedgerReconciliationService service;

    public SubLedgerReconciliationController(SubLedgerReconciliationService service) {
        this.service = service;
    }

    @GetMapping
    public List<SubLedgerReconciliationService.Row> audit(@RequestParam(required = false) String asOf) {
        return service.audit(CurrentUser.get().companyId(), asOf == null ? null : LocalDate.parse(asOf));
    }
}
