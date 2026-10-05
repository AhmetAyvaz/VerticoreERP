package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.ChannelOrderService;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreOrderProcessor;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    public ChannelOrderController(ChannelOrderService service, StoreOrderProcessor processor) {
        this.processor = processor;
        this.service = service;
    }

    @GetMapping
    public List<OrderDto> list(@RequestParam(required = false) String status, @RequestParam(required = false) Long storefrontId) {
        return service.list(CurrentUser.get().companyId(), status, storefrontId);
    }

    @GetMapping("/{id}")
    public OrderDto get(@PathVariable Long id) {
        return service.get(CurrentUser.get().companyId(), id);
    }

    @PostMapping("/{id}/approve")
    public OrderDto approve(@PathVariable Long id) {
        var u = CurrentUser.get();
        service.approvePayment(u.companyId(), id, u.userId());
        return processor.process(u.companyId(), id); // vitrin siparişi: ERP siparişi şimdi üretilir
    }

    @PostMapping("/{id}/reject")
    public OrderDto reject(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return service.rejectPayment(u.companyId(), id, body.get("reason"), u.userId());
    }

    @PostMapping("/{id}/cancel")
    public OrderDto cancel(@PathVariable Long id, @RequestBody Map<String, String> body) {
        var u = CurrentUser.get();
        return service.cancel(u.companyId(), id, body.get("reason"), u.userId());
    }

    @PostMapping("/{id}/retry")
    public OrderDto retry(@PathVariable Long id) {
        var u = CurrentUser.get();
        service.retry(u.companyId(), id, u.userId());
        return processor.process(u.companyId(), id);
    }
}
