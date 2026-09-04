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

    // bkz. PROGRESS madde 136 MODÜL 3 - RFQ → PurchaseOffer akışı + kıyaslama matrisi.
    @PostMapping("/{id}/send-rfq")
    public List<com.serp.domain.order.PurchaseOffer> sendRfq(@PathVariable Long id, @RequestBody Map<String, List<Long>> body) {
        return service.sendRfq(CurrentUser.get().companyId(), id,
                body.getOrDefault("supplierIds", List.of()), CurrentUser.get().userId());
    }

    @GetMapping("/{id}/comparison")
    public com.serp.web.dto.PurchaseComparisonMatrixDto comparison(@PathVariable Long id) {
        return service.comparison(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/offers/{offerId}/select-and-order")
    public com.serp.domain.order.PurchaseOrder selectAndOrder(@PathVariable Long offerId, @RequestBody(required = false) Map<String, Object> body) {
        Long warehouseId = body != null && body.get("warehouseId") != null
                ? Long.valueOf(String.valueOf(body.get("warehouseId"))) : null;
        return service.selectAndOrder(CurrentUser.get().companyId(), offerId, CurrentUser.get().userId(), warehouseId);
    }

    // ── bkz. PROGRESS madde 136 MODÜL 3 - eski hafif RfqQuote akışı emekliye ayrıldı (geri uyumluluk). ──
    @Deprecated
    @GetMapping("/{id}/quotes")
    public List<RfqQuote> quotes(@PathVariable Long id) {
        return service.quotes(CurrentUser.get().companyId(), id);
    }

    @Deprecated
    @PostMapping("/{id}/quotes")
    public RfqQuote addQuote(@PathVariable Long id, @RequestBody RfqQuote q) {
        q.setRequisitionId(id);
        return service.addQuote(CurrentUser.get().companyId(), q);
    }

    @Deprecated
    @PostMapping("/quotes/{quoteId}/select")
    public RfqQuote selectQuote(@PathVariable Long quoteId) {
        return service.selectQuote(CurrentUser.get().companyId(), quoteId);
    }

    public record CreateReq(PurchaseRequisition header, List<PurchaseRequisitionItem> items) {}
}
