package com.serp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreCheckoutService.CheckoutRequest;
import com.serp.service.StoreCheckoutService.Invoice;
import com.serp.service.StoreCheckoutService.Prepared;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.payment.IyzicoClient;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1/§6.1 - Faz S / S5c. iyzico Checkout Form ile kartlı ödeme.
 * <ul>
 * <li>{@link #start}: sepet doğrulanır, fiyat/teslimat bağlamı KİLİTLENİR ({@code store_payments.request_json}), iyzico'da form başlatılır. Sipariş henüz yoktur,
 * stok rezerve edilmez ("rezerv yalnız ödeme anında").</li>
 * <li>{@link #complete}: iyzico tarayıcıyı geri yönlendirir; sonuç İYZİCO'DAN sorgulanır (tarayıcıdan gelen hiçbir değer güvenilmez: tutar, para birimi ve conversationId
 * kendi kaydımızla eşleşmeli). Aynı jeton tekrar gelirse (yenileme/çift istek) aynı sonuç döner: durum geçişi atomik "sahiplenme"yle tek kez yapılır.</li>
 * <li>Para alındıktan sonra ERP siparişi üretilemezse (stok/risk/depo) sipariş KAYBOLMAZ: kanal siparişi "Hata" olur, kurum çalışanı yeniden dener; ödeme kaydı başarılı kalır.</li>
 * </ul>
 * TCKN yalnız bu çağrıda iyzico'ya iletilir; saklanmaz, loglanmaz, kilit bağlamına girmez.
 */
@Service
public class StorePaymentService {

    public record CardCheckout(String idempotencyKey, String deliveryMethod, Long addressId, Invoice invoice, String identityNumber) {}

    public record Started(String paymentPageUrl) {}

    public record Result(boolean ok, String status, String orderNo, String message) {}

    private static final Logger log = LoggerFactory.getLogger(StorePaymentService.class);
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final String INIT_PATH = "/payment/iyzipos/checkoutform/initialize/auth/ecom";
    private static final String DETAIL_PATH = "/payment/iyzipos/checkoutform/auth/ecom/detail";

    private final JdbcTemplate jdbc;
    private final StoreCheckoutService checkout;
    private final ChannelOrderService channelOrders;
    private final IntegrationConfigService integrations;
    private final IyzicoClient iyzico;
    private final String callbackBaseOverride;
    private final StorefrontRepository storefronts;

    public StorePaymentService(JdbcTemplate jdbc, StoreCheckoutService checkout, ChannelOrderService channelOrders, IntegrationConfigService integrations, IyzicoClient iyzico,
            StorefrontRepository storefronts, @Value("${serp.storefront.callback-base-url:}") String callbackBaseOverride) {
        this.jdbc = jdbc;
        this.storefronts = storefronts;
        this.checkout = checkout;
        this.channelOrders = channelOrders;
        this.integrations = integrations;
        this.iyzico = iyzico;
        this.callbackBaseOverride = callbackBaseOverride;
    }

    public Started start(Storefront sf, SessionPrincipal who, CardCheckout c, String clientIp) {
        IntegrationContext ctx = context(sf);
        String key = c.idempotencyKey() == null ? "" : c.idempotencyKey().trim();
        var existing = jdbc.queryForList("SELECT status, payment_page_url FROM store_payments WHERE storefront_id = ? AND account_id = ? AND idempotency_key = ?", sf.getId(), who.accountId(), key);
        if (!existing.isEmpty()) { // aynı istek tekrarı: yeni ödeme açılmaz
            Map<String, Object> row = existing.get(0);
            if ("INITIATED".equals(row.get("status")) && row.get("payment_page_url") != null) {
                return new Started((String) row.get("payment_page_url"));
            }
            throw new BusinessRuleViolationException("Bu ödeme isteği zaten işlendi.");
        }
        String tckn = c.identityNumber() == null ? "" : c.identityNumber().trim();
        if (!validTckn(tckn)) {
            throw new BusinessRuleViolationException("T.C. kimlik numarası geçersiz (kartlı ödemede yasal olarak gereklidir; saklanmaz).");
        }
        Prepared p = checkout.prepare(sf, who, new CheckoutRequest(key, c.deliveryMethod(), c.addressId(), "CREDIT_CARD", c.invoice()), true);
        BigDecimal amount = p.cart().gross().add(p.shippingFee());
        String conversationId = UUID.randomUUID().toString();
        Long paymentId = jdbc.queryForObject("INSERT INTO store_payments (company_id, storefront_id, account_id, idempotency_key, conversation_id, amount, currency, request_json) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id", Long.class, sf.getCompanyId(), sf.getId(), who.accountId(), key, conversationId, amount, p.cart().currency(), json(p));
        try {
            JsonNode r = iyzico.call(ctx, INIT_PATH, initBody(sf, who, p, tckn, conversationId, paymentId, clientIp));
            if (!"success".equalsIgnoreCase(r.path("status").asText())) {
                throw new BusinessRuleViolationException("Ödeme başlatılamadı: " + r.path("errorMessage").asText("bilinmeyen hata"));
            }
            String token = r.path("token").asText("");
            String url = r.path("paymentPageUrl").asText("");
            if (token.isEmpty() || url.isEmpty()) {
                throw new BusinessRuleViolationException("Ödeme sağlayıcısı ödeme sayfası bilgisi vermedi.");
            }
            jdbc.update("UPDATE store_payments SET provider_token = ?, payment_page_url = ?, updated_at = now() WHERE id = ?", token, url, paymentId);
            return new Started(url);
        } catch (RuntimeException e) {
            jdbc.update("UPDATE store_payments SET status = 'FAILED', error_message = ?, updated_at = now() WHERE id = ? AND status = 'INITIATED'", clip(e.getMessage()), paymentId);
            throw e;
        }
    }

    /**
     * iyzico webhook (bkz. PROGRESS Faz T / T5): müşteri ödeme sayfasından dönmeden sekmeyi kapatsa bile kart ödemesi siparişe çevrilir. Gövdedeki hiçbir değere güvenilmez:
     * sonuç yine iyzico'dan sorgulanır ({@link #complete}); imza başlığı geliyorsa ek olarak doğrulanır (yanlışsa reddedilir). Bilinmeyen token sessizce yok sayılır.
     * Sorgu başarısız olursa istisna fırlar (HTTP 5xx) ve iyzico 15 dakikada bir en çok 3 kez yeniden dener.
     */
    public void webhook(JsonNode body, String signature) {
        String token = body.path("token").asText("");
        if (!"CHECKOUT_FORM_AUTH".equals(body.path("iyziEventType").asText()) || token.isEmpty() || token.length() > 200) {
            return;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT storefront_id FROM store_payments WHERE provider_token = ?", token);
        if (rows.isEmpty()) {
            return;
        }
        Storefront sf = storefronts.findById(((Number) rows.get(0).get("storefront_id")).longValue()).filter(s -> !Boolean.TRUE.equals(s.getIsDeleted())).orElse(null);
        if (sf == null) {
            return;
        }
        if (signature != null && !signature.isBlank()) {
            String secret = context(sf).get("secretKey", "");
            if (secret.isBlank()) {
                throw new BusinessRuleViolationException("Webhook imzası doğrulanamadı (iyzico gizli anahtarı tanımlı değil).");
            }
            String expected = IyzicoClient.webhookSignatureV3(secret, body.path("iyziEventType").asText(), body.path("iyziPaymentId").asText(), token,
                    body.path("paymentConversationId").asText(), body.path("status").asText());
            if (!java.security.MessageDigest.isEqual(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8), signature.trim().toLowerCase(java.util.Locale.ROOT).getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                throw new BusinessRuleViolationException("Webhook imzası geçersiz.");
            }
        }
        complete(sf, token);
    }

    public Result complete(Storefront sf, String token) {
        if (token == null || token.isBlank() || token.length() > 200) {
            throw new BusinessRuleViolationException("Ödeme bilgisi bulunamadı.");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM store_payments WHERE provider_token = ? AND storefront_id = ?", token, sf.getId());
        if (rows.isEmpty()) {
            throw new BusinessRuleViolationException("Ödeme kaydı bulunamadı.");
        }
        Map<String, Object> row = rows.get(0);
        long id = ((Number) row.get("id")).longValue();
        String status = (String) row.get("status");
        if ("INITIATED".equals(status)) {
            JsonNode d = iyzico.call(context(sf), DETAIL_PATH, detailBody((String) row.get("conversation_id"), token));
            String outcome = outcome(d, row);
            String paymentRef = d.path("paymentId").asText(null);
            // atomik sahiplenme: eşzamanlı iki dönüşten yalnız biri durumu değiştirir
            int won = jdbc.update("UPDATE store_payments SET status = ?, provider_payment_id = ?, error_message = ?, updated_at = now() WHERE id = ? AND status = 'INITIATED'",
                    outcome, paymentRef, "FAILED".equals(outcome) ? clip(failureMessage(d)) : null, id);
            if (won == 0) {
                return resultOf(id);
            }
            String cardUserKey = d.path("cardUserKey").asText("");
            if (!cardUserKey.isEmpty() && !"FAILED".equals(outcome)) { // müşteri "kartımı sakla" dediyse iyzico anahtarı döner
                jdbc.update("UPDATE storefront_accounts SET card_user_key = ? WHERE id = ?", cardUserKey, row.get("account_id"));
            }
            status = outcome;
        }
        if ("FAILED".equals(status)) {
            return resultOf(id);
        }
        // SUCCESS/VERIFYING: siparişi (yoksa) oluştur - önceki deneme sipariş açmadan kesilmişse buradan tamamlanır (kanal siparişi dış kimliğe göre idempotent)
        if (row.get("channel_order_id") == null) {
            finalizeOrder(sf, id, row, "VERIFYING".equals(status));
        }
        return resultOf(id);
    }

    /**
     * Ödenmiş kartlı siparişin tamamını iade eder: önce iyzico İPTAL (aynı gün, komisyonsuz), olmazsa İADE (v2, ödeme numarasıyla tam tutar). Hiçbiri olmazsa istisna
     * fırlatır (çağıran işlem geri alınır). Kartlı ödemesi olmayan ya da zaten iade edilmiş sipariş için bir şey yapmaz.
     */
    public void refund(Storefront sf, Long channelOrderId, String clientIp) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, provider_payment_id, amount, conversation_id, refunded_at FROM store_payments WHERE channel_order_id = ? AND company_id = ? AND status IN ('SUCCESS', 'VERIFYING')",
                channelOrderId, sf.getCompanyId());
        if (rows.isEmpty() || rows.get(0).get("refunded_at") != null || rows.get(0).get("provider_payment_id") == null) {
            return;
        }
        Map<String, Object> row = rows.get(0);
        IntegrationContext ctx = context(sf);
        String ip = clientIp == null || clientIp.isBlank() ? "127.0.0.1" : clientIp;
        String paymentId = (String) row.get("provider_payment_id");
        String method = "CANCEL";
        JsonNode r = iyzico.call(ctx, "/payment/cancel", refundBody(row, paymentId, ip, null));
        if (!"success".equalsIgnoreCase(r.path("status").asText())) {
            method = "REFUND";
            r = iyzico.call(ctx, "/v2/payment/refund", refundBody(row, paymentId, ip, ((BigDecimal) row.get("amount")).toPlainString()));
        }
        if (!"success".equalsIgnoreCase(r.path("status").asText())) {
            throw new BusinessRuleViolationException("Ödeme iadesi ödeme kuruluşu tarafından reddedildi: " + r.path("errorMessage").asText("bilinmeyen hata"));
        }
        jdbc.update("UPDATE store_payments SET refunded_at = now(), refund_method = ?, updated_at = now() WHERE id = ?", method, row.get("id"));
    }

    private static String refundBody(Map<String, Object> row, String paymentId, String ip, String price) {
        ObjectNode n = JSON.createObjectNode();
        n.put("locale", "tr");
        n.put("conversationId", (String) row.get("conversation_id"));
        n.put("paymentId", paymentId);
        if (price != null) {
            n.put("price", price);
        }
        n.put("ip", ip);
        return n.toString();
    }

    // ───────────────────────────── iç ─────────────────────────────

    private void finalizeOrder(Storefront sf, long id, Map<String, Object> row, boolean verifying) {
        Long accountId = ((Number) row.get("account_id")).longValue();
        Prepared p = read((String) row.get("request_json"));
        String ref = StoreCheckoutService.externalRef(accountId, (String) row.get("idempotency_key"));
        String paymentId = (String) jdbc.queryForList("SELECT provider_payment_id FROM store_payments WHERE id = ?", String.class, id).stream().findFirst().orElse(null);
        OrderDto co = checkout.recordPaidOrder(sf, accountId, p, ref, paymentId, verifying);
        jdbc.update("UPDATE store_payments SET channel_order_id = ?, updated_at = now() WHERE id = ?", co.id(), id);
        if (!verifying) {
            try {
                checkout.processErp(sf, co, p);
            } catch (RuntimeException e) {
                // para alındı: sipariş kaybolmaz, kurum çalışanı "Hata" listesinden yeniden dener
                log.warn("Kartlı sipariş ERP'ye işlenemedi (kanal siparişi {}): {}", co.channelOrderNo(), e.getMessage());
                channelOrders.markError(sf.getCompanyId(), co.id(), e.getMessage());
            }
        }
    }

    private Result resultOf(long id) {
        Map<String, Object> r = jdbc.queryForMap("SELECT status, error_message, channel_order_id FROM store_payments WHERE id = ?", id);
        if ("FAILED".equals(r.get("status"))) {
            return new Result(false, "FAILED", null, (String) r.get("error_message"));
        }
        OrderDto co = channelOrders.get(((Number) jdbc.queryForObject("SELECT company_id FROM store_payments WHERE id = ?", Long.class, id)).longValue(), ((Number) r.get("channel_order_id")).longValue());
        return new Result(true, co.status(), co.channelOrderNo(), null);
    }

    /** İyzico sonucu + yerel kayıtla eşleşme: SUCCESS / VERIFYING (fraud incelemesi) / FAILED. */
    private static String outcome(JsonNode d, Map<String, Object> row) {
        if (!"success".equalsIgnoreCase(d.path("status").asText()) || !"SUCCESS".equalsIgnoreCase(d.path("paymentStatus").asText())) {
            return "FAILED";
        }
        BigDecimal paid = new BigDecimal(d.path("paidPrice").asText("0"));
        boolean matches = row.get("conversation_id").equals(d.path("conversationId").asText())
                && paid.compareTo((BigDecimal) row.get("amount")) == 0 && row.get("currency").equals(d.path("currency").asText());
        if (!matches) {
            return "FAILED"; // tutar/kimlik uyuşmazlığı: sahte ya da bozuk dönüş
        }
        int fraud = d.path("fraudStatus").asInt(1);
        return fraud == 0 ? "VERIFYING" : fraud < 0 ? "FAILED" : "SUCCESS";
    }

    private static String failureMessage(JsonNode d) {
        String m = d.path("errorMessage").asText("");
        return m.isEmpty() ? "Ödeme tamamlanamadı." : m;
    }

    private IntegrationContext context(Storefront sf) {
        var ctx = sf.getPaymentIntegrationId() != null ? integrations.resolveById(sf.getCompanyId(), sf.getPaymentIntegrationId())
                : integrations.resolveActive(sf.getCompanyId(), IntegrationCategory.PAYMENT_GATEWAY);
        return ctx.filter(c -> IyzicoClient.PROVIDER_CODE.equals(c.providerCode()))
                .orElseThrow(() -> new BusinessRuleViolationException("Kartla ödeme bu mağazada etkin değil."));
    }

    private String callbackUrl(Storefront sf) {
        String base = callbackBaseOverride.isBlank() ? "https://" + sf.getDomain() : callbackBaseOverride.replaceAll("/+$", "");
        return base + "/odeme/sonuc";
    }

    private String initBody(Storefront sf, SessionPrincipal who, Prepared p, String tckn, String conversationId, Long paymentId, String ip) {
        Map<String, Object> acc = jdbc.queryForMap("SELECT phone, card_user_key FROM storefront_accounts WHERE id = ?", who.accountId());
        String fullName = who.fullName() == null || who.fullName().isBlank() ? "Müşteri" : who.fullName().trim();
        int cut = fullName.lastIndexOf(' ');
        String name = cut > 0 ? fullName.substring(0, cut) : fullName;
        String surname = cut > 0 ? fullName.substring(cut + 1) : fullName;
        var ship = p.ship();
        String phone = ship != null ? ship.phone() : (String) acc.get("phone");
        String addr = ship != null ? ship.addressLine() : "Mağazadan teslim";
        String city = ship != null ? ship.city() : "Türkiye";
        ObjectNode root = JSON.createObjectNode();
        root.put("locale", "tr");
        root.put("conversationId", conversationId);
        String total = p.cart().gross().add(p.shippingFee()).toPlainString();
        root.put("price", total);
        root.put("paidPrice", total);
        root.put("currency", p.cart().currency());
        root.put("basketId", "SP" + paymentId);
        root.put("paymentGroup", "PRODUCT");
        root.put("callbackUrl", callbackUrl(sf));
        root.putArray("enabledInstallments").add(1);
        if (acc.get("card_user_key") != null) {
            root.put("cardUserKey", (String) acc.get("card_user_key")); // kayıtlı kartlar ödeme sayfasında görünür
        }
        ObjectNode buyer = root.putObject("buyer");
        buyer.put("id", "A" + who.accountId());
        buyer.put("name", name);
        buyer.put("surname", surname);
        buyer.put("gsmNumber", phone == null ? "" : phone.replaceAll("[^0-9+]", ""));
        buyer.put("email", who.email());
        buyer.put("identityNumber", tckn);
        buyer.put("registrationAddress", addr);
        buyer.put("ip", ip == null || ip.isBlank() ? "127.0.0.1" : ip);
        buyer.put("city", city);
        buyer.put("country", "Turkey");
        for (String k : List.of("shippingAddress", "billingAddress")) {
            ObjectNode a = root.putObject(k);
            a.put("contactName", ship != null ? ship.fullName() : fullName);
            a.put("city", city);
            a.put("country", "Turkey");
            a.put("address", addr);
        }
        ArrayNode items = root.putArray("basketItems");
        for (var l : p.cart().lines()) {
            ObjectNode it = items.addObject();
            it.put("id", String.valueOf(l.productId()));
            it.put("name", l.name());
            it.put("category1", "Ürün");
            it.put("itemType", "PHYSICAL");
            it.put("price", l.lineGross().toPlainString());
        }
        if (p.shippingFee().signum() > 0) { // iyzico: sepet kalemleri toplamı = price olmalı
            ObjectNode it = items.addObject();
            it.put("id", "KARGO");
            it.put("name", "Kargo ve hizmet bedeli");
            it.put("category1", "Hizmet");
            it.put("itemType", "VIRTUAL");
            it.put("price", p.shippingFee().toPlainString());
        }
        return root.toString();
    }

    private static String detailBody(String conversationId, String token) {
        ObjectNode n = JSON.createObjectNode();
        n.put("locale", "tr");
        n.put("conversationId", conversationId);
        n.put("token", token);
        return n.toString();
    }

    /** T.C. kimlik no sağlama (11 hane, ilk hane 0 değil, 10. ve 11. hane kuralları). */
    static boolean validTckn(String t) {
        if (t == null || !t.matches("[1-9][0-9]{10}")) {
            return false;
        }
        int[] d = t.chars().map(c -> c - '0').toArray();
        int odd = d[0] + d[2] + d[4] + d[6] + d[8];
        int even = d[1] + d[3] + d[5] + d[7];
        int d10 = ((odd * 7 - even) % 10 + 10) % 10;
        int d11 = (odd + even + d[9]) % 10;
        return d[9] == d10 && d[10] == d11;
    }

    private static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Ödeme bağlamı hazırlanamadı.");
        }
    }

    private static Prepared read(String s) {
        try {
            return JSON.readValue(s, Prepared.class);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Ödeme bağlamı okunamadı.");
        }
    }

    private static String clip(String s) {
        return s == null ? null : s.substring(0, Math.min(s.length(), 500));
    }
}
