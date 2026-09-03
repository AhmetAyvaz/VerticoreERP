package com.serp.web;

import com.serp.domain.finance.ProfessionalReceipt;
import com.serp.security.CurrentUser;
import com.serp.service.ProfessionalReceiptService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-SMM / e-Müstahsil Makbuzu ekranı. */
@RestController
@RequestMapping("/api/accounting/professional-receipts")
public class ProfessionalReceiptController {

    private final ProfessionalReceiptService service;

    public ProfessionalReceiptController(ProfessionalReceiptService service) {
        this.service = service;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return service.list(CurrentUser.get().companyId()).stream().map(ProfessionalReceiptController::view).toList();
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody ProfessionalReceipt body) {
        return view(service.create(CurrentUser.get().companyId(), body, CurrentUser.get().userId()));
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(@PathVariable Long id) {
        return view(service.cancel(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    private static Map<String, Object> view(ProfessionalReceipt r) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", r.getId());
        m.put("receiptType", r.getReceiptType());
        m.put("receiptNumber", r.getReceiptNumber());
        m.put("receiptDate", r.getReceiptDate());
        m.put("partyName", r.getPartyName());
        m.put("partyTckn", r.getPartyTckn());
        m.put("description", r.getDescription());
        m.put("grossAmount", r.getGrossAmount());
        m.put("withholdingRate", r.getWithholdingRate());
        m.put("withholdingAmount", r.getWithholdingAmount());
        m.put("vatRate", r.getVatRate());
        m.put("vatAmount", r.getVatAmount());
        m.put("netPayable", r.getNetPayable());
        m.put("expenseAccount", r.getExpenseAccount());
        m.put("cashBankAccountId", r.getCashBankAccountId());
        m.put("journalEntryId", r.getJournalEntryId());
        m.put("status", r.getStatus());
        return m;
    }
}
