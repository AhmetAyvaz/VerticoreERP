package com.serp.web;

import com.serp.domain.finance.MealTicketProvider;
import com.serp.domain.finance.MealTicketSettlement;
import com.serp.security.CurrentUser;
import com.serp.service.MealTicketReconciliationService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008] / [TC-POS-004]) - Yemek Çeki Firması + Mutabakat. */
@RestController
@RequestMapping("/api/finance/meal-tickets")
public class MealTicketController {

    private final MealTicketReconciliationService service;

    public MealTicketController(MealTicketReconciliationService service) {
        this.service = service;
    }

    @GetMapping("/providers")
    public List<Map<String, Object>> providers() {
        return service.providers(CurrentUser.get().companyId()).stream().map(MealTicketController::providerView).toList();
    }

    @PostMapping("/providers")
    public Map<String, Object> saveProvider(@RequestBody MealTicketProvider body) {
        return providerView(service.saveProvider(CurrentUser.get().companyId(), body));
    }

    // bkz. "UI/UX Standardizasyonu" yönergesi madde F - Firma Listesi + tam sayfa form.
    @GetMapping("/providers/{id}")
    public Map<String, Object> provider(@PathVariable Long id) {
        return providerView(service.getProvider(CurrentUser.get().companyId(), id));
    }

    @PutMapping("/providers/{id}")
    public Map<String, Object> updateProvider(@PathVariable Long id, @RequestBody MealTicketProvider body) {
        return providerView(service.updateProvider(CurrentUser.get().companyId(), id, body));
    }

    @PatchMapping("/providers/{id}/status")
    public Map<String, Object> setProviderStatus(@PathVariable Long id, @RequestParam boolean active) {
        return providerView(service.setProviderActive(CurrentUser.get().companyId(), id, active));
    }

    @GetMapping("/settlements")
    public List<Map<String, Object>> settlements() {
        return service.settlements(CurrentUser.get().companyId()).stream().map(MealTicketController::settlementView).toList();
    }

    @GetMapping("/preview")
    public MealTicketReconciliationService.Preview preview(@RequestParam Long providerId,
            @RequestParam String from, @RequestParam String to) {
        return service.preview(CurrentUser.get().companyId(), providerId, LocalDate.parse(from), LocalDate.parse(to));
    }

    @PostMapping("/settle")
    public Map<String, Object> settle(@RequestBody Map<String, Object> body) {
        Long companyId = CurrentUser.get().companyId();
        Long providerId = Long.valueOf(String.valueOf(body.get("providerId")));
        LocalDate from = LocalDate.parse(String.valueOf(body.get("from")));
        LocalDate to = LocalDate.parse(String.valueOf(body.get("to")));
        Long bankAccountId = body.get("bankAccountId") == null ? null : Long.valueOf(String.valueOf(body.get("bankAccountId")));
        return settlementView(service.settle(companyId, providerId, from, to, bankAccountId, CurrentUser.get().userId()));
    }

    @PostMapping("/settlements/{id}/reverse")
    public Map<String, Object> reverse(@PathVariable Long id) {
        return settlementView(service.reverse(CurrentUser.get().companyId(), id, CurrentUser.get().userId()));
    }

    private static Map<String, Object> providerView(MealTicketProvider p) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", p.getId());
        m.put("name", p.getName());
        m.put("code", p.getCode());
        m.put("commissionRate", p.getCommissionRate());
        m.put("commissionVatRate", p.getCommissionVatRate());
        m.put("receivableAccount", p.getReceivableAccount());
        m.put("settlementBankAccountId", p.getSettlementBankAccountId());
        m.put("settlementDay", p.getSettlementDay());
        m.put("isActive", p.getIsActive());
        return m;
    }

    private static Map<String, Object> settlementView(MealTicketSettlement s) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("id", s.getId());
        m.put("providerId", s.getProviderId());
        m.put("periodFrom", s.getPeriodFrom());
        m.put("periodTo", s.getPeriodTo());
        m.put("grossAmount", s.getGrossAmount());
        m.put("commissionAmount", s.getCommissionAmount());
        m.put("commissionVat", s.getCommissionVat());
        m.put("netAmount", s.getNetAmount());
        m.put("bankAccountId", s.getBankAccountId());
        m.put("journalEntryId", s.getJournalEntryId());
        m.put("reversalEntryId", s.getReversalEntryId());
        m.put("status", s.getStatus());
        return m;
    }
}
