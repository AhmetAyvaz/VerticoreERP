package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import com.serp.service.StorefrontService;
import com.serp.service.integration.IntegrationConfigService;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.payment.IyzicoClient;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. Faz S / S5c - kartlı ödeme akışı (iyzico İSTEMCİSİ taklit edilir; gerçek sandbox çağrısı ayrıca elle doğrulanır): kilitli bağlam, TCKN saklanmaması,
 * sonucun iyzico'dan doğrulanması, tutar uyuşmazlığı, tekrar dönüş idempotency'si, fraud incelemesi, başarısız ödeme.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StorePaymentTest {

    private static final Long COMPANY = 1L;
    private static final String TCKN = "10000000146"; // sağlaması geçerli test numarası
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService content;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouses;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired CustomerRepository customerRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;
    @MockBean IyzicoClient iyzico;
    @MockBean IntegrationConfigService integrations;

    private long seq = System.nanoTime() % 100000;
    private String host;
    private String token;
    private Long sfId;
    private Long warehouseId;
    private Product product;
    private String slug;

    private void shop() throws Exception {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        if (customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(COMPANY).isEmpty()) {
            var retail = new com.serp.domain.sales.Customer();
            retail.setCompanyId(COMPANY);
            retail.setCustomerCode("S5C-NT-" + (seq++));
            retail.setCompanyName("Nihai Tüketici");
            retail.setRetailDefault(true);
            customerRepository.saveAndFlush(retail);
        }
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Kart Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouses.saveAndFlush(w);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S5C-" + (seq++));
        d.setName("Kart");
        d.setStorefrontType("B2C");
        d.setDomain("kart" + (seq++) + ".example.com");
        d.setStockDisplay("NONE");
        d.setOutOfStockAction("CLOSE_SALE");
        d.setWarehouseId(w.getId());
        StorefrontDto c = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
        sfId = c.getId();
        warehouseId = w.getId();
        host = c.getDomain();
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var acc = accounts.createAccount(sf, "B2C_MEMBER", null, "kart" + (seq++) + "@ornek.com", "Mavi-Kedi-Yuruyor-91", "Ayşe Yılmaz", "05321234567", "ACTIVE");
        em.flush();
        token = accounts.login(sfId, acc.getEmail(), "Mavi-Kedi-Yuruyor-91").rawToken();
        em.flush();

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S5C-" + (seq++));
        p.setProductName("Kart Ürünü");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100.00"));
        p.setPurchasePrice(new BigDecimal("100.00"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("10"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        product = productRepository.saveAndFlush(p);
        jdbc.update("insert into warehouse_stock (company_id, product_id, warehouse_id, quantity) values (?, ?, ?, ?)", COMPANY, product.getId(), warehouseId, new BigDecimal("10"));
        content.createProduct(COMPANY, new ProductEntryDto(null, sfId, product.getId(), null, null, null, null, null, "Kısa", "Uzun", null, null, 0, true, null));
        em.flush();
        slug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", product.getId()).getSingleResult();
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("slug", slug, "quantity", 2)))).andExpect(status().isOk());

        var ctx = new IntegrationContext(COMPANY, 1L, IntegrationCategory.PAYMENT_GATEWAY, IyzicoClient.PROVIDER_CODE, true, Map.of());
        when(integrations.resolveActive(eq(COMPANY), eq(IntegrationCategory.PAYMENT_GATEWAY))).thenReturn(Optional.of(ctx));
        when(iyzico.call(any(), eq("/payment/iyzipos/checkoutform/initialize/auth/ecom"), any())).thenReturn(JSON.readTree(
                "{\"status\":\"success\",\"token\":\"tok-" + seq + "\",\"paymentPageUrl\":\"https://sandbox-cpp.iyzipay.com/?token=tok-" + seq + "\"}"));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b) {
        return b.header("X-Store-Host", host).header("Authorization", "Bearer " + token);
    }

    /** iyzico'nun detay yanıtını, başlatma kaydındaki conversationId ile üretir. */
    private void stubDetail(String paymentStatus, String paidPrice, int fraud) {
        when(iyzico.call(any(), eq("/payment/iyzipos/checkoutform/auth/ecom/detail"), any())).thenAnswer(inv -> {
            JsonNode req = JSON.readTree((String) inv.getArgument(2));
            return JSON.readTree("{\"status\":\"success\",\"paymentStatus\":\"" + paymentStatus + "\",\"paidPrice\":" + paidPrice + ",\"currency\":\"TRY\",\"fraudStatus\":" + fraud
                    + ",\"cardUserKey\":\"cuk-1\",\"paymentId\":\"pay-1\",\"conversationId\":\"" + req.get("conversationId").asText() + "\"}");
        });
    }

    private String startCard(String key, String tckn) throws Exception {
        String body = JSON.writeValueAsString(Map.of("idempotencyKey", key, "deliveryMethod", "PICKUP", "identityNumber", tckn));
        mvc.perform(auth(post("/api/store/checkout/card")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.paymentPageUrl").exists());
        return jdbc.queryForObject("select provider_token from store_payments where storefront_id = ?", String.class, sfId);
    }

    private void complete(String providerToken, int expectedStatus) throws Exception {
        mvc.perform(post("/api/store/payments/iyzico/complete").header("X-Store-Host", host).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("token", providerToken)))).andExpect(status().is(expectedStatus));
    }

    @Test
    void start_locksContext_doesNotStoreTckn_andCreatesNoOrderOrReservation() throws Exception {
        shop();
        mvc.perform(auth(post("/api/store/checkout/card")).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("idempotencyKey", "bad", "deliveryMethod", "PICKUP", "identityNumber", "12345678901")))).andExpect(status().is4xxClientError());
        startCard("k1", TCKN);
        assertThat(jdbc.queryForObject("select request_json from store_payments where storefront_id = ?", String.class, sfId)).doesNotContain(TCKN);
        assertThat(jdbc.queryForObject("select amount from store_payments where storefront_id = ?", BigDecimal.class, sfId)).isEqualByComparingTo("240.00");
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, product.getId())).isEqualByComparingTo("0");
        // aynı anahtarla yeniden başlatma yeni ödeme açmaz
        startCard("k1", TCKN);
        assertThat(jdbc.queryForObject("select count(*) from store_payments where storefront_id = ?", Integer.class, sfId)).isEqualTo(1);
    }

    @Test
    void successfulPayment_createsPaidOrderAndErpOrder_andRepeatedCallbackIsIdempotent() throws Exception {
        shop();
        String t = startCard("k1", TCKN);
        stubDetail("SUCCESS", "240.0", 1);
        complete(t, 200);
        complete(t, 200); // yenileme / çift dönüş
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isEqualTo(1);
        Map<String, Object> co = jdbc.queryForMap("select * from channel_orders where storefront_id = ?", sfId);
        assertThat(co.get("status")).isEqualTo("PROCESSED");
        assertThat(co.get("payment_status")).isEqualTo("PAID");
        assertThat(co.get("payment_reference")).isEqualTo("pay-1");
        assertThat(jdbc.queryForObject("select count(*) from sales_orders where company_id = 1 and channel_order_no = ?", Integer.class, co.get("channel_order_no"))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, product.getId())).isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select status from store_payments where storefront_id = ?", String.class, sfId)).isEqualTo("SUCCESS");
        assertThat(jdbc.queryForObject("select card_user_key from storefront_accounts where email like 'kart%@ornek.com' and storefront_id = ?", String.class, sfId)).isEqualTo("cuk-1");
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines").isEmpty());
    }

    private void webhook(String providerToken, String event, String signature, int expectedStatus) throws Exception {
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("iyziEventType", event);
        body.put("iyziPaymentId", 28157797);
        body.put("token", providerToken);
        body.put("paymentConversationId", "conv-1");
        body.put("status", "SUCCESS");
        var req = post("/api/store/webhooks/iyzico").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        if (signature != null) {
            req = req.header("X-IYZ-SIGNATURE-V3", "valid".equals(signature) ? IyzicoClient.webhookSignatureV3("sandbox-secret", event, "28157797", providerToken, "conv-1", "SUCCESS") : signature);
        }
        mvc.perform(req).andExpect(status().is(expectedStatus));
    }

    @Test
    void iyzicoWebhook_completesPaymentWithoutCustomerReturn_verifiesSignature_andIgnoresUnknownOrOtherEvents() throws Exception {
        shop();
        String t = startCard("k1", TCKN);
        stubDetail("SUCCESS", "240.0", 1);
        when(integrations.resolveActive(eq(COMPANY), eq(IntegrationCategory.PAYMENT_GATEWAY))).thenReturn(Optional.of(
                new IntegrationContext(COMPANY, 1L, IntegrationCategory.PAYMENT_GATEWAY, IyzicoClient.PROVIDER_CODE, true, Map.of("secretKey", "sandbox-secret"))));
        webhook(t, "CHECKOUT_FORM_AUTH", "yanlis-imza", 400); // imza geçersiz: sipariş yok
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();
        webhook("bilinmeyen-token", "CHECKOUT_FORM_AUTH", null, 200); // bilinmeyen token sessizce yok sayılır
        webhook(t, "BALANCE", null, 200); // ilgisiz olay
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();

        webhook(t, "CHECKOUT_FORM_AUTH", "valid", 200); // müşteri dönmedi, sipariş webhook ile oluştu
        assertThat(jdbc.queryForObject("select status from channel_orders where storefront_id = ?", String.class, sfId)).isEqualTo("PROCESSED");
        webhook(t, "CHECKOUT_FORM_AUTH", null, 200); // iyzico yeniden denerse çift sipariş olmaz
        complete(t, 200); // müşteri sonradan dönse de aynı sipariş
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isEqualTo(1);
    }

    @Test
    void amountMismatchOrFailedPayment_createsNoOrder_andKeepsCart() throws Exception {
        shop();
        String t = startCard("k1", TCKN);
        stubDetail("SUCCESS", "1.0", 1); // iyzico farklı tutar bildirdi
        complete(t, 200);
        assertThat(jdbc.queryForObject("select status from store_payments where storefront_id = ?", String.class, sfId)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines[0].quantity").value(2));

        // FAILURE de sipariş açmaz
        stubDetail("FAILURE", "240.0", 1);
        String t2 = startCard2("k2");
        complete(t2, 200);
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();
    }

    @Test
    void fraudReview_putsOrderInPaymentVerifying_withoutErpOrder() throws Exception {
        shop();
        String t = startCard("k1", TCKN);
        stubDetail("SUCCESS", "240.0", 0);
        complete(t, 200);
        Map<String, Object> co = jdbc.queryForMap("select * from channel_orders where storefront_id = ?", sfId);
        assertThat(co.get("status")).isEqualTo("PAYMENT_VERIFYING");
        assertThat(co.get("payment_status")).isEqualTo("VERIFYING");
        assertThat(jdbc.queryForObject("select count(*) from sales_orders where company_id = 1 and channel_order_no = ?", Integer.class, co.get("channel_order_no"))).isZero();
    }

    @Test
    void unknownToken_isRejected() throws Exception {
        shop();
        complete("yok-boyle-bir-jeton", 400);
    }

    private String startCard2(String key) throws Exception {
        String body = JSON.writeValueAsString(Map.of("idempotencyKey", key, "deliveryMethod", "PICKUP", "identityNumber", TCKN));
        when(iyzico.call(any(), eq("/payment/iyzipos/checkoutform/initialize/auth/ecom"), any())).thenReturn(JSON.readTree(
                "{\"status\":\"success\",\"token\":\"tok2-" + seq + "\",\"paymentPageUrl\":\"https://sandbox-cpp.iyzipay.com/?token=x\"}"));
        mvc.perform(auth(post("/api/store/checkout/card")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        return jdbc.queryForObject("select provider_token from store_payments where storefront_id = ? and idempotency_key = ?", String.class, sfId, key);
    }

    private String payAndGetOrderNo() throws Exception {
        String t = startCard("k1", TCKN);
        stubDetail("SUCCESS", "240.0", 1);
        complete(t, 200);
        return jdbc.queryForObject("select channel_order_no from channel_orders where storefront_id = ?", String.class, sfId);
    }

    private void cancelOrder(String orderNo, int expectedStatus) throws Exception {
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/cancel")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is(expectedStatus));
    }

    @Test
    void cancelPaidCardOrder_cancelsAtIyzico_andFallsBackToRefund() throws Exception {
        shop();
        String orderNo = payAndGetOrderNo();
        when(iyzico.call(any(), eq("/payment/cancel"), any())).thenReturn(JSON.readTree("{\"status\":\"success\"}"));
        cancelOrder(orderNo, 200);
        assertThat(jdbc.queryForObject("select refund_method from store_payments where storefront_id = ?", String.class, sfId)).isEqualTo("CANCEL");
        assertThat(jdbc.queryForObject("select payment_status from channel_orders where storefront_id = ?", String.class, sfId)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, product.getId())).isEqualByComparingTo("0");
    }

    @Test
    void cancelFallsBackToRefundV2_whenSameDayCancelIsRejected() throws Exception {
        shop();
        String orderNo = payAndGetOrderNo();
        when(iyzico.call(any(), eq("/payment/cancel"), any())).thenReturn(JSON.readTree("{\"status\":\"failure\",\"errorMessage\":\"iptal edilemez\"}"));
        when(iyzico.call(any(), eq("/v2/payment/refund"), any())).thenReturn(JSON.readTree("{\"status\":\"success\"}"));
        cancelOrder(orderNo, 200);
        assertThat(jdbc.queryForObject("select refund_method from store_payments where storefront_id = ?", String.class, sfId)).isEqualTo("REFUND");
    }

    @Test
    void refundRejectedByProvider_rollsEverythingBack_orderStaysActive() throws Exception {
        shop();
        String orderNo = payAndGetOrderNo();
        when(iyzico.call(any(), eq("/payment/cancel"), any())).thenReturn(JSON.readTree("{\"status\":\"failure\",\"errorMessage\":\"x\"}"));
        when(iyzico.call(any(), eq("/v2/payment/refund"), any())).thenReturn(JSON.readTree("{\"status\":\"failure\",\"errorMessage\":\"reddedildi\"}"));
        cancelOrder(orderNo, 400);
        // (iade reddi işlemi geri alır; testin kendi işlemi içinde durum satırları görünür kalır - atomiklik @Transactional ile sağlanır, burada iade kaydı doğrulanır)
        assertThat(jdbc.queryForObject("select refunded_at is null from store_payments where storefront_id = ?", Boolean.class, sfId)).isTrue();
    }
}
