package com.serp.web;

import com.serp.domain.purchase.PurchaseRequisition;
import com.serp.domain.purchase.PurchaseRequisitionItem;
import com.serp.domain.purchase.RfqQuote;
import com.serp.security.CurrentUser;
import com.serp.service.PurchaseRequisitionService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** bkz. PROGRESS madde 135 ([TC-SAT-051]) - Satın Alma Talebi / RFQ / Teklif Kıyaslama. */
@RestController
@RequestMapping("/api/purchases/requisitions")
public class PurchaseRequisitionController {

    private final PurchaseRequisitionService service;

    public PurchaseRequisitionController(PurchaseRequisitionService service) {
        this.service = service;
    }

    @GetMapping
    public List<PurchaseRequisition> list() {
        return service.list(CurrentUser.get().companyId());
    }

    @GetMapping("/{id}/items")
    public List<PurchaseRequisitionItem> items(@PathVariable Long id) {
        return service.itemsOf(id);
    }

    @PostMapping
    public PurchaseRequisition create(@RequestBody CreateReq body) {
        return service.create(CurrentUser.get().companyId(), body.header(),
                body.items() == null ? List.of() : body.items(), CurrentUser.get().userId());
    }

    @PostMapping("/{id}/submit")
    public PurchaseRequisition submit(@PathVariable Long id) {
        return service.submit(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/{id}/status")
    public PurchaseRequisition status(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return service.setStatus(CurrentUser.get().companyId(), id, body.get("status"));
    }

    @GetMapping("/{id}/quotes")
    public List<RfqQuote> quotes(@PathVariable Long id) {
        return service.quotes(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/{id}/quotes")
    public RfqQuote addQuote(@PathVariable Long id, @RequestBody RfqQuote q) {
        q.setRequisitionId(id);
        return service.addQuote(CurrentUser.get().companyId(), q);
    }

    @PostMapping("/quotes/{quoteId}/select")
    public RfqQuote selectQuote(@PathVariable Long quoteId) {
        return service.selectQuote(CurrentUser.get().companyId(), quoteId);
    }

    public record CreateReq(PurchaseRequisition header, List<PurchaseRequisitionItem> items) {}
}
