package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ChannelOrderService;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreOrderProcessor;
import com.serp.service.StoreQuoteService;
import com.serp.service.StoreReportService;
import com.serp.service.StoreReturnService;
import com.serp.service.StoreShipmentService;
import com.serp.service.StoreShipmentService.Shipment;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. Faz S / S2d - Kanal Siparişleri (STOREFRONT.ORDERS). Sipariş oluşturma ve işlendi/hata işaretleri sistem hattındadır (S4-S5);
 * kurum çalışanı yalnız onay / ret / iptal / yeniden dene yapar.
 */
@RestController
@RequestMapping("/api/storefront/orders")
public class ChannelOrderController {

    private final ChannelOrderService service;

    private final StoreOrderProcessor processor;
    private final StoreShipmentService shipments;
    private final StoreReturnService returns;
    private final StoreQuoteService quotes;
    private final StoreReportService reports;
    private final com.serp.service.StoreChequeService cheques;

    public ChannelOrderController(ChannelOrderService service, StoreOrderProcessor processor, StoreShipmentService shipments, StoreReturnService returns, StoreQuoteService quotes, StoreReportService reports, com.serp.service.StoreChequeService cheques) {
        this.cheques = cheques;
        this.reports = reports;
        this.quotes = quotes;
        this.shipments = shipments;
        this.returns = returns;
        this.processor = processor;
        this.service = service;
    }

    @GetMapping
    public List<OrderDto> list(@RequestParam(required = false) String status, @RequestParam(required = false) Long storefrontId) {
        return service.list(CurrentUser.get().companyId(), status, storefrontId);
    }

    @GetMapping("/by-sales-order/{salesOrderId}")
    public OrderDto bySalesOrder(@PathVariable Long salesOrderId) {
        return service.bySalesOrder(CurrentUser.get().companyId(), salesOrderId).orElse(null);
    }

    /** Satış Siparişleri sekme sayaçları ve en son sorunun gerekçesi (üst çubuk bildirimi). */
    @GetMapping("/attention")
    public ChannelOrderService.Attention attention() {
        return service.attention(CurrentUser.get().companyId());
    }

    @GetMapping("/{id}")
    public OrderDto get(@PathVariable Long id) {
        return service.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/{id}/approve")
    public OrderDto approve(@PathVariable Long id) {
        var u = CurrentUser.get();
        if (cheques.isChequeOrder(u.companyId(), id)) {
            throw new com.serp.service.BusinessRuleViolationException("Çek/senet ödemeli sipariş Finans > Çek/Senet Teyit ekranında fotoğraflarla incelenip onaylanır.");
        }
        service.approvePayment(u.companyId(), id, u.userId());
        return processor.process(u.companyId(), id); // vitrin siparişi: ERP siparişi şimdi üretilir
    }

    @PostMapping("/{id}/reject")
    public OrderDto reject(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        var o = service.rejectPayment(u.companyId(), id, body.get("reason"), u.userId());
        cheques.closeOpen(u.companyId(), id, "REJECTED", body.get("reason"));
        return o;
    }

    @PostMapping("/{id}/cancel")
    public OrderDto cancel(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        var o = service.cancel(u.companyId(), id, body.get("reason"), u.userId());
        cheques.closeOpen(u.companyId(), id, "CANCELLED", body.get("reason"));
        return o;
    }

    @PostMapping("/{id}/retry")
    public OrderDto retry(@PathVariable Long id) {
        var u = CurrentUser.get();
        service.retry(u.companyId(), id, u.userId());
        return processor.process(u.companyId(), id);
    }

    @GetMapping("/{id}/shipment")
    public Shipment shipment(@PathVariable Long id) {
        return shipments.get(CurrentUser.get().companyId(), id).orElse(null);
    }

    @PutMapping("/{id}/shipment")
    public Shipment saveShipment(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return shipments.save(u.companyId(), id, body.get("carrier"), body.get("trackingNo"), body.get("trackingUrl"), u.userId());
    }

    @PostMapping("/{id}/shipment/status")
    public Shipment shipmentStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return shipments.setStatus(CurrentUser.get().companyId(), id, body.get("status"));
    }

    @GetMapping("/returns")
    public List<StoreReturnService.Request> returns(@RequestParam(required = false) String status) {
        return returns.list(CurrentUser.get().companyId(), status);
    }

    @PostMapping("/returns/{requestId}/decide")
    public StoreReturnService.Request decideReturn(@PathVariable Long requestId, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return returns.decide(u.companyId(), requestId, "APPROVE".equals(body.get("decision")), body.get("note"), u.userId());
    }

    @PostMapping("/returns/{requestId}/refund")
    public StoreReturnService.Request refundReturn(@PathVariable Long requestId) {
        return returns.refund(CurrentUser.get().companyId(), requestId);
    }

    @GetMapping("/quotes")
    public List<StoreQuoteService.Request> quoteRequests(@RequestParam(required = false) String status) {
        return quotes.requests(CurrentUser.get().companyId(), status);
    }

    /** Teklif talebinden ERP satış teklifi taslağı üretir; çalışan Teklif ekranında düzenleyip gönderir. */
    @PostMapping("/quotes/{quoteId}/create-offer")
    public Map<String, Object> createOffer(@PathVariable Long quoteId) {
        var u = CurrentUser.get();
        return Map.of("salesOfferId", quotes.createOffer(u.companyId(), quoteId, u.userId()));
    }

    @PostMapping("/quotes/{quoteId}/reply")
    public Map<String, Object> replyQuote(@PathVariable Long quoteId, @RequestBody Map<String, String> body) {
        quotes.reply(CurrentUser.get().companyId(), quoteId, body.get("message"));
        return Map.of("ok", true);
    }

    /** Vitrin özet raporu (ciro, sipariş, en çok satan, terk edilen sepet). Test siparişleri hariçtir. */
    @GetMapping("/report")
    public StoreReportService.Report report(@RequestParam Long storefrontId, @RequestParam(defaultValue = "30") int days) {
        return reports.report(CurrentUser.get().companyId(), storefrontId, days, 24);
    }

    /** Etkin kargo entegrasyonu var mı (UI düğmesi): {code, name, simulated} ya da boş. */
    @GetMapping("/carrier")
    public Map<String, Object> carrier() {
        return shipments.availableCarrier(CurrentUser.get().companyId()).orElse(Map.of());
    }

    /** Gönderiyi kargo firması API'siyle açar (etiket + takip no). */
    @PostMapping("/{id}/shipment/auto")
    public Shipment autoShip(@PathVariable Long id) {
        var u = CurrentUser.get();
        return shipments.autoShip(u.companyId(), id, u.userId());
    }

    @GetMapping("/{id}/shipment/label")
    public org.springframework.http.ResponseEntity<byte[]> label(@PathVariable Long id) {
        return shipments.label(CurrentUser.get().companyId(), id).map(e -> org.springframework.http.ResponseEntity.ok().header("Content-Type", e.getKey())
                .header("Content-Disposition", "inline; filename=\"etiket\"").body(e.getValue())).orElse(org.springframework.http.ResponseEntity.notFound().build());
    }
}
