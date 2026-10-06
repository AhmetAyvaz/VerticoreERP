package com.serp.web.store;

import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreCheckoutService;
import com.serp.service.StoreCheckoutService.Address;
import com.serp.service.StoreCheckoutService.AddressInput;
import com.serp.service.StoreCheckoutService.CheckoutRequest;
import com.serp.service.StoreCheckoutService.Totals;
import com.serp.service.StoreOrderCancellationService;
import com.serp.service.StoreOrderEditService;
import com.serp.service.StoreOrderQueryService;
import com.serp.service.StoreReturnService;
import com.serp.service.StoreOrderQueryService.Detail;
import com.serp.service.StoreOrderQueryService.Summary;
import com.serp.service.StorePaymentService;
import com.serp.service.StorePaymentService.CardCheckout;
import com.serp.service.StorePaymentService.Result;
import com.serp.service.StorePaymentService.Started;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S5b - adres defteri ve sipariş verme. Tutar istemciden alınmaz; sipariş yalnız sunucudaki güncel sepetten oluşur. */
@RestController
@RequestMapping("/api/store")
public class StoreCheckoutController {

    /** Müşteriye dönen sipariş özeti: iç alanlar (payload, hata ayrıntısı, ERP no) sızdırılmaz. */
    public record OrderView(String orderNo, String status, String paymentMethod, String paymentStatus, java.math.BigDecimal net, java.math.BigDecimal vat,
            java.math.BigDecimal shippingFee, java.math.BigDecimal total, String currency) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final com.serp.service.StoreChequeIntake cheques;
    private final StoreCheckoutService checkout;
    private final StorePaymentService payments;
    private final StoreOrderQueryService orders;
    private final StoreOrderCancellationService cancellations;
    private final StoreOrderEditService edits;
    private final StoreReturnService returns;
    private final com.serp.service.StoreApprovalService approvals;

    public StoreCheckoutController(StoreContextResolver resolver, StoreRateLimiter limiter, StoreCheckoutService checkout, StorePaymentService payments, StoreOrderQueryService orders, StoreOrderCancellationService cancellations, StoreOrderEditService edits, StoreReturnService returns, com.serp.service.StoreApprovalService approvals, com.serp.service.StoreChequeIntake cheques) {
        this.cheques = cheques;
        this.approvals = approvals;
        this.edits = edits;
        this.returns = returns;
        this.resolver = resolver;
        this.limiter = limiter;
        this.checkout = checkout;
        this.payments = payments;
        this.orders = orders;
        this.cancellations = cancellations;
    }

    @GetMapping("/addresses")
    public List<Address> addresses(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        return checkout.addresses(c.storefront(), c.principal());
    }

    @PostMapping("/addresses")
    public Address addAddress(HttpServletRequest req, @RequestBody AddressInput in) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "address", 30);
        return checkout.addAddress(c.storefront(), c.principal(), in);
    }

    @DeleteMapping("/addresses/{id}")
    public Map<String, Object> deleteAddress(HttpServletRequest req, @PathVariable Long id) {
        StoreContext c = resolver.resolve(req, true, false);
        checkout.deleteAddress(c.storefront(), c.principal(), id);
        return Map.of("ok", true);
    }

    public record CompleteBody(String token) {}

    /** Kartlı ödemeyi başlatır; dönen adrese müşteri yönlendirilir. TCKN yalnız bu istekte gelir, saklanmaz. */
    @PostMapping("/checkout/card")
    public Started startCard(HttpServletRequest req, @RequestBody CardCheckout body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "checkout", 10);
        return payments.start(c.storefront(), c.principal(), body, c.clientIp());
    }

    /** iyzico dönüşü (Next geçidi sunucudan çağırır). Oturum çerezi cross-site POST'ta gelmez; güvenlik iyzico'dan sonuç sorgulamaktan gelir. */
    @PostMapping("/payments/iyzico/complete")
    public Result complete(HttpServletRequest req, @RequestBody CompleteBody body) {
        StoreContext c = resolver.resolve(req, false, true);
        limiter.check(c, "pay-complete", 30);
        return payments.complete(c.storefront(), body.token());
    }

    /** Çek/senet fotoğrafı yükler (JPEG/PNG/WEBP, en çok 3 MB); dönen kimlik sipariş isteğindeki {@code imageIds}'e konur. Yalnız B2B bayi hesabı. */
    @PostMapping(value = "/cheques/images", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadChequeImage(HttpServletRequest req, @org.springframework.web.bind.annotation.RequestParam String side,
            @org.springframework.web.bind.annotation.RequestParam org.springframework.web.multipart.MultipartFile file) throws java.io.IOException {
        StoreContext c = resolver.resolve(req, true, false);
        if (!"B2B".equals(c.storefront().getStorefrontType())) {
            throw new com.serp.service.BusinessRuleViolationException("Çek/senet yalnız bayi portalında kullanılabilir.");
        }
        limiter.check(c, "cheque-image", 30);
        return Map.of("id", cheques.storeImage(c.storefront().getCompanyId(), c.principal().accountId(), side, file.getBytes()));
    }

    /** iyzico webhook (Checkout Form). Host/oturum gerekmez; ödeme token'ıyla tanınır, sonuç iyzico'dan sorgulanır. Başarıda 200 döner (iyzico yalnız 2xx kabul sayar); imza yanlışsa reddedilir. */
    @PostMapping("/webhooks/iyzico")
    public Map<String, Object> iyzicoWebhook(@RequestBody com.fasterxml.jackson.databind.JsonNode body, @org.springframework.web.bind.annotation.RequestHeader(name = "X-IYZ-SIGNATURE-V3", required = false) String signature) {
        payments.webhook(body, signature);
        return Map.of("ok", true);
    }

    @GetMapping("/orders")
    public List<Summary> orders(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        return orders.list(c.storefront(), c.principal());
    }

    @GetMapping("/orders/{orderNo}")
    public Detail order(HttpServletRequest req, @PathVariable String orderNo) {
        StoreContext c = resolver.resolve(req, true, false);
        return orders.get(c.storefront(), c.principal(), orderNo);
    }

    /** Seçime göre kargo ücreti ve genel toplam (hiçbir şey kaydetmez). */
    public record CancelBody(String reason) {}

    public record AddressBody(Long addressId) {}

    @PostMapping("/orders/{orderNo}/address")
    public Map<String, Object> changeAddress(HttpServletRequest req, @PathVariable String orderNo, @RequestBody AddressBody body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "order-edit", 20);
        edits.changeAddress(c.storefront(), c.principal(), orderNo, body.addressId());
        return Map.of("ok", true);
    }

    @PostMapping("/orders/{orderNo}/return")
    public StoreReturnService.Request requestReturn(HttpServletRequest req, @PathVariable String orderNo, @RequestBody CancelBody body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "order-return", 10);
        return returns.request(c.storefront(), c.principal(), orderNo, body.reason());
    }

    @PostMapping("/orders/{orderNo}/cancel")
    public OrderView cancel(HttpServletRequest req, @PathVariable String orderNo, @RequestBody(required = false) CancelBody body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "order-cancel", 10);
        OrderDto o = cancellations.cancel(c.storefront(), c.principal(), orderNo, body == null ? null : body.reason(), c.clientIp());
        return new OrderView(o.channelOrderNo(), o.status(), o.paymentMethod(), o.paymentStatus(), o.netTotal(), o.vatTotal(), o.shippingFee(), o.grandTotal(), o.currency());
    }

    @PostMapping("/checkout/quote")
    public Totals quote(HttpServletRequest req, @RequestBody CheckoutRequest body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "quote", 60);
        return checkout.quote(c.storefront(), c.principal(), body);
    }

    @PostMapping("/checkout")
    public OrderView place(HttpServletRequest req, @RequestBody CheckoutRequest body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "checkout", 10);
        if (approvals.needsApproval(c.storefront(), c.principal(), body)) { // sipariş veren limiti aştı: yönetici onayına düşer
            approvals.request(c.storefront(), c.principal(), body);
            return new OrderView(null, "APPROVAL_REQUIRED", body.paymentMethod(), null, null, null, null, null, null);
        }
        OrderDto o = checkout.place(c.storefront(), c.principal(), body);
        return new OrderView(o.channelOrderNo(), o.status(), o.paymentMethod(), o.paymentStatus(), o.netTotal(), o.vatTotal(), o.shippingFee(), o.grandTotal(), o.currency());
    }
}
