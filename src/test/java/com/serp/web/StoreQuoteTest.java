package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.SalesOfferService;
import com.serp.service.StoreQuoteService;
import com.serp.service.StoreSystemActor;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import com.serp.service.StorefrontService;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S8c - bayi teklif akışı: talep (sepet boşalır) → ERP teklif taslağı (bayi göremez) → gönderim → karşı teklif → yeniden gönderim → kabul → ERP siparişi; rol/bayi kısıtları. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreQuoteTest {

    private static final Long COMPANY = 1L;
    private static final String PASSWORD = "Mavi-Kedi-Yuruyor-91";
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService content;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired CustomerRepository customerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouses;
    @Autowired StoreQuoteService quotes;
    @Autowired SalesOfferService offers;
    @Autowired StoreSystemActor systemActor;
    @Autowired com.serp.service.StoreShipmentService shipments;
    @Autowired com.serp.service.StoreChequeService cheques;
    @Autowired com.serp.service.DealerUserService dealerUsers;
    @Autowired com.serp.service.ChannelOrderService channelOrders;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;
    private String host;
    private Long sfId;
    private Customer dealer;
    private Product product;
    private String slug;

    private String account(String role) {
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var acc = accounts.createAccount(sf, "B2B_USER", role, "teklif" + (seq++) + "@ornek.com", PASSWORD, "Bayi", null, "ACTIVE");
        acc.setCustomerId(dealer.getId());
        em.flush();
        String t = accounts.login(sfId, acc.getEmail(), PASSWORD).rawToken();
        em.flush();
        return t;
    }

    private void setup() throws Exception {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Teklif Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouses.saveAndFlush(w);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S8C-" + (seq++));
        d.setName("Bayi");
        d.setStorefrontType("B2B");
        d.setDomain("teklif" + (seq++) + ".example.com");
        d.setWarehouseId(w.getId());
        StorefrontDto c = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
        sfId = c.getId();
        host = c.getDomain();
        dealer = new Customer();
        dealer.setCompanyId(COMPANY);
        dealer.setCustomerCode("S8C-C-" + (seq++));
        dealer.setCompanyName("Bayi A.Ş.");
        dealer = customerRepository.saveAndFlush(dealer);

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S8C-" + (seq++));
        p.setProductName("Teklif Ürünü");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("100.00"));
        p.setPurchasePrice(new BigDecimal("100.00"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("50"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        product = productRepository.saveAndFlush(p);
        jdbc.update("insert into warehouse_stock (company_id, product_id, warehouse_id, quantity) values (?, ?, ?, ?)", COMPANY, product.getId(), w.getId(), new BigDecimal("50"));
        content.createProduct(COMPANY, new ProductEntryDto(null, sfId, product.getId(), null, null, null, null, null, "Kısa", "Uzun", null, null, 0, true, null));
        em.flush();
        slug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", product.getId()).getSingleResult();
    }

    private MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder b) {
        return b.header("X-Store-Host", host).header("Authorization", "Bearer " + token);
    }

    private void addToCart(String token, int qty) throws Exception {
        mvc.perform(as(token, post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("slug", slug, "quantity", qty)))).andExpect(status().isOk());
    }

    @Test
    void fullNegotiationLoop_requestOfferCounterAcceptCreatesOrder() throws Exception {
        setup();
        String admin = account("ADMIN");
        addToCart(admin, 10);
        mvc.perform(as(admin, post("/api/store/quotes")).contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Toplu alım\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.id").exists());
        mvc.perform(as(admin, get("/api/store/cart"))).andExpect(jsonPath("$.lines").isEmpty()); // sepet talebe taşındı
        Long quoteId = jdbc.queryForObject("select id from store_quotes where storefront_id = ?", Long.class, sfId);
        mvc.perform(as(admin, get("/api/store/quotes/" + quoteId))).andExpect(jsonPath("$.status").value("REQUESTED")).andExpect(jsonPath("$.offer").doesNotExist());

        // kabul/ret henüz teklif yokken olmaz
        mvc.perform(as(admin, post("/api/store/quotes/" + quoteId + "/accept"))).andExpect(status().is4xxClientError());

        // kurum ERP teklif taslağı üretir - bayi taslağı görmez
        Long offerId = quotes.createOffer(COMPANY, quoteId, systemActor.userId(COMPANY));
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> quotes.createOffer(COMPANY, quoteId, null));
        mvc.perform(as(admin, get("/api/store/quotes/" + quoteId))).andExpect(jsonPath("$.offer").doesNotExist());
        var draft = offers.get(COMPANY, offerId);
        assertThat(draft.getItems()).hasSize(1);
        assertThat(draft.getItems().get(0).getQuantity()).isEqualByComparingTo("10");

        // gönderilince bayi görür
        systemActor.run(COMPANY, () -> offers.transition(COMPANY, offerId, OfferStatus.SENT));
        mvc.perform(as(admin, get("/api/store/quotes/" + quoteId))).andExpect(jsonPath("$.status").value("OFFERED")).andExpect(jsonPath("$.offer.status").value("SENT"))
                .andExpect(jsonPath("$.offer.lines[0].quantity").value(10));

        // karşı teklif mesajı
        mvc.perform(as(admin, post("/api/store/quotes/" + quoteId + "/counter")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"%5 daha iyi fiyat?\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].author").value("DEALER"));
        quotes.reply(COMPANY, quoteId, "Revize ettik");
        mvc.perform(as(admin, get("/api/store/quotes/" + quoteId))).andExpect(jsonPath("$.messages.length()").value(2));

        // kabul → ERP siparişi
        mvc.perform(as(admin, post("/api/store/quotes/" + quoteId + "/accept"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACCEPTED"));
        Long orderId = jdbc.queryForObject("select sales_order_id from store_quotes where id = ?", Long.class, quoteId);
        assertThat(orderId).isNotNull();
        assertThat(jdbc.queryForObject("select customer_id from sales_orders where id = ?", Long.class, orderId)).isEqualTo(dealer.getId());
        assertThat(offers.get(COMPANY, offerId).getStatus()).isEqualTo(OfferStatus.CONVERTED_TO_ORDER); // kabul + siparişe dönüşüm
        mvc.perform(as(admin, post("/api/store/quotes/" + quoteId + "/accept"))).andExpect(status().is4xxClientError()); // ikinci kabul yok
    }

    @Test
    void rejectAndRoleAndOwnershipRules() throws Exception {
        setup();
        String admin = account("ADMIN");
        String viewer = account("VIEWER");
        addToCart(admin, 2);
        mvc.perform(as(viewer, post("/api/store/quotes")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError()); // yalnız yönetici/sipariş veren
        mvc.perform(as(admin, post("/api/store/quotes")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        Long quoteId = jdbc.queryForObject("select id from store_quotes where storefront_id = ?", Long.class, sfId);
        Long offerId = quotes.createOffer(COMPANY, quoteId, systemActor.userId(COMPANY));
        systemActor.run(COMPANY, () -> offers.transition(COMPANY, offerId, OfferStatus.SENT));

        // başka bayi görmez
        Customer other = new Customer();
        other.setCompanyId(COMPANY);
        other.setCustomerCode("S8C-O-" + (seq++));
        other.setCompanyName("Diğer Bayi");
        other = customerRepository.saveAndFlush(other);
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var acc = accounts.createAccount(sf, "B2B_USER", "ADMIN", "diger" + (seq++) + "@ornek.com", PASSWORD, "Diğer", null, "ACTIVE");
        acc.setCustomerId(other.getId());
        em.flush();
        String otherToken = accounts.login(sfId, acc.getEmail(), PASSWORD).rawToken();
        em.flush();
        mvc.perform(as(otherToken, get("/api/store/quotes/" + quoteId))).andExpect(status().is4xxClientError());

        mvc.perform(as(admin, post("/api/store/quotes/" + quoteId + "/reject"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(offers.get(COMPANY, offerId).getStatus()).isEqualTo(OfferStatus.REJECTED);
        mvc.perform(as(admin, post("/api/store/quotes/" + quoteId + "/counter")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"x\"}")).andExpect(status().is4xxClientError()); // sonuçlanmış
    }

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    private Long uploadImage(String token, String side) throws Exception {
        String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/store/cheques/images")
                .file(new org.springframework.mock.web.MockMultipartFile("file", "cek.png", "image/png", PNG)).param("side", side).header("X-Store-Host", host).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).get("id").asLong();
    }

    private Map<String, Object> chequeBody(String key, String amount, List<Long> images, String number) {
        Map<String, Object> cheque = new java.util.HashMap<>(Map.of("type", "CEK", "number", number, "bankName", "Test Bankası", "drawerName", "Test Ticaret A.Ş.", "dueDate", java.time.LocalDate.now().plusDays(60).toString(),
                "amount", new java.math.BigDecimal(amount), "imageIds", images));
        return Map.of("idempotencyKey", key, "deliveryMethod", "PICKUP", "paymentMethod", "CHEQUE_NOTE", "cheques", List.of(cheque));
    }

    @Test
    void chequePayment_requiresPhotosAndMatchingTotal_thenFinanceReviewsAndApproves_orRejects() throws Exception {
        setup();
        String admin = account("ADMIN");
        addToCart(admin, 2); // 240 TL
        Map<String, Object> bad = Map.of("idempotencyKey", "ch0", "deliveryMethod", "PICKUP", "paymentMethod", "CHEQUE_NOTE");
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(bad))).andExpect(status().is4xxClientError()); // evrak bilgisi yok
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/store/cheques/images").file(new org.springframework.mock.web.MockMultipartFile("file", "x.txt", "text/plain", "merhaba".getBytes()))
                .param("side", "FRONT").header("X-Store-Host", host).header("Authorization", "Bearer " + admin)).andExpect(status().is4xxClientError()); // fotoğraf değil

        Long front = uploadImage(admin, "FRONT");
        Long back = uploadImage(admin, "BACK");
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(chequeBody("ch1", "240.00", List.of(front), "CK-" + seq)))).andExpect(status().is4xxClientError()); // arka yüz yok
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(chequeBody("ch2", "100.00", List.of(front, back), "CK-" + seq)))).andExpect(status().is4xxClientError()); // toplam uyuşmuyor
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();

        // carinin azami ortalama vadesi (30 gün) aşılırsa (evrak vadesi 60 gün) bildirim kabul edilmez; sınırsızken kabul edilir
        jdbc.update("update customers set max_cheque_term_days = 30 where id = ?", dealer.getId());
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(chequeBody("ch2b", "240.00", List.of(front, back), "CK-" + seq))))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("azami ortalama vade")));
        jdbc.update("update customers set max_cheque_term_days = null where id = ?", dealer.getId());

        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(chequeBody("ch3", "240.00", List.of(front, back), "CK-" + seq)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"));
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        assertThat(jdbc.queryForObject("select count(*) from store_cheque_submissions where channel_order_id = ? and status = 'SUBMITTED'", Integer.class, coId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from store_cheque_images where submission_id is not null and company_id = 1 and id in (?, ?)", Integer.class, front, back)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from checks_notes where company_id = 1 and party_id = ?", Integer.class, dealer.getId())).isZero(); // fiziksel evrak gelene kadar ERP portföyünde yok
        assertThat(jdbc.queryForObject("select count(*) from sales_orders where company_id = 1 and source_channel = 'B2B' and channel_order_no = (select channel_order_no from channel_orders where id = ?)", Integer.class, coId)).isZero();

        // Finans incelemesi: tutar hariç alan düzeltilir, onayda sipariş düşer
        var sub = cheques.byOrder(COMPANY, coId).get(0);
        assertThat(sub.images()).hasSize(2);
        var edit = new com.serp.service.StoreChequeService.Edit(sub.number() + "-D", sub.bankName(), "Merkez Şube", "123456", sub.drawerName(), "1234567890", null, "İstanbul", null, sub.dueDate());
        assertThat(cheques.update(COMPANY, sub.id(), edit).branchName()).isEqualTo("Merkez Şube");
        assertThat(cheques.isChequeOrder(COMPANY, coId)).isTrue();
        var done = systemActor.run(COMPANY, () -> cheques.approveOrder(COMPANY, coId, 1L));
        assertThat(done.status()).isEqualTo("PROCESSED");
        assertThat(jdbc.queryForObject("select count(*) from store_cheque_submissions where channel_order_id = ? and status = 'APPROVED'", Integer.class, coId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select payment_status from sales_orders where id = ?", String.class, done.salesOrderId())).isEqualTo("PAID");
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> cheques.update(COMPANY, sub.id(), edit)); // onaylı evrak düzeltilemez

        // fiziksel evrak gelmeden vitrin sevkiyatı açılmaz
        jdbc.update("update channel_orders set delivery_method = 'SHIPMENT' where id = ?", coId);
        var lock = org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> shipments.save(COMPANY, coId, "MNG", "T1", null, 1L));
        assertThat(lock.getMessage()).contains("teslim alınmadan");
        // teslim alma: ERP çek/senet portföyüne girer (şirkette 'Alınan Çekler' hesap tanımı yoksa ERP kendi hatasını verir - geliştirme DB'sindeki şirket 1 fixture'ı)
        Long subId = cheques.byOrder(COMPANY, coId).get(0).id();
        boolean received = systemActor.run(COMPANY, () -> {
            try {
                cheques.receive(COMPANY, subId, 1L);
                return true;
            } catch (com.serp.service.BusinessRuleViolationException e) {
                assertThat(e.getMessage()).contains("Muhasebe Hesap");
                return false;
            }
        });
        if (received) {
            assertThat(jdbc.queryForObject("select count(*) from checks_notes where company_id = 1 and party_id = ? and drawer_name = 'Test Ticaret A.Ş.'", Integer.class, dealer.getId())).isEqualTo(1);
            assertThat(jdbc.queryForObject("select status from store_cheque_submissions where id = ?", String.class, subId)).isEqualTo("RECEIVED");
            org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> cheques.receive(COMPANY, subId, 1L)); // ikinci kez işlenmez
        }

        // ikinci sipariş reddedilir
        addToCart(admin, 1); // 120 TL
        Long f2 = uploadImage(admin, "FRONT");
        Long b2 = uploadImage(admin, "BACK");
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(chequeBody("ch4", "120.00", List.of(f2, b2), "CK-R" + seq)))).andExpect(status().isOk());
        Long co2 = jdbc.queryForObject("select id from channel_orders where storefront_id = ? and grand_total = 120", Long.class, sfId);
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> cheques.rejectOrder(COMPANY, co2, " ", 1L));
        assertThat(cheques.rejectOrder(COMPANY, co2, "Çek okunmuyor", 1L).status()).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from store_cheque_submissions where channel_order_id = ?", String.class, co2)).isEqualTo("REJECTED");
    }

    @Test
    void onAccountOverRiskLimit_isBlockedOrHeldForReviewByParameter() throws Exception {
        setup();
        String admin = account("ADMIN");
        jdbc.update("update customers set risk_limit = 100 where id = ?", dealer.getId()); // sipariş 240 TL: limit aşılır
        em.flush();
        em.clear();
        addToCart(admin, 2);
        Map<String, Object> body = Map.of("idempotencyKey", "oa1", "deliveryMethod", "PICKUP", "paymentMethod", "ON_ACCOUNT");
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))).andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("risk limitinizi aşıyor"))); // varsayılan BLOCK
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();

        jdbc.update("update system_parameters set param_value = 'REVIEW' where company_id = 1 and param_key = 'STORE_ON_ACCOUNT_LIMIT_ACTION'");
        em.clear();
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"));
        mvc.perform(as(admin, get("/api/store/orders"))).andExpect(jsonPath("$[0].statusText").value("Onay bekleniyor"));
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        assertThat(jdbc.queryForObject("select status_reason from channel_orders where id = ?", String.class, coId)).contains("Risk limiti aşıldı");
        assertThat(jdbc.queryForObject("select count(*) from sales_orders where company_id = 1 and channel_order_no = (select channel_order_no from channel_orders where id = ?)", Integer.class, coId)).isZero();
    }

    private Long approvedChequeOrder(String admin, String key) throws Exception {
        addToCart(admin, 1); // 120 TL
        Long front = uploadImage(admin, "FRONT");
        Long back = uploadImage(admin, "BACK");
        mvc.perform(as(admin, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(chequeBody(key, "120.00", List.of(front, back), "CK-" + key + seq)))).andExpect(status().isOk());
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ? order by id desc limit 1", Long.class, sfId);
        assertThat(systemActor.run(COMPANY, () -> cheques.approveOrder(COMPANY, coId, 1L)).status()).isEqualTo("PROCESSED");
        return coId;
    }

    @Test
    void chequeDeadline_warnsOrCancelsByParameter_andBouncedCheckCancelsOnlyUnshippedOrders() throws Exception {
        setup();
        String admin = account("ADMIN");
        Long overdue = approvedChequeOrder(admin, "d1");
        Long bounced = approvedChequeOrder(admin, "d2");
        Long shipped = approvedChequeOrder(admin, "d3");
        assertThat(cheques.attention(COMPANY).overdue()).isZero();

        // süre dolmadı: hiçbiri iptal olmaz; dolunca WARN (varsayılan) yalnız uyarı sayar
        jdbc.update("update store_cheque_submissions set reviewed_at = now() - interval '10 days' where channel_order_id = ?", overdue);
        assertThat(cheques.attention(COMPANY).overdue()).isEqualTo(1);
        cheques.enforceDeliveryDeadline();
        assertThat(jdbc.queryForObject("select status from channel_orders where id = ?", String.class, overdue)).isEqualTo("PROCESSED");
        // CANCEL: sipariş ve ERP siparişi iptal, evrak bildirimi kapanır
        jdbc.update("update system_parameters set param_value = 'CANCEL' where company_id = 1 and param_key = 'STORE_CHEQUE_OVERDUE_ACTION'");
        em.flush();
        em.clear();
        cheques.enforceDeliveryDeadline();
        assertThat(jdbc.queryForObject("select status from channel_orders where id = ?", String.class, overdue)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from sales_orders where id = (select sales_order_id from channel_orders where id = ?)", String.class, overdue)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from store_cheque_submissions where channel_order_id = ?", String.class, overdue)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from channel_orders where id = ?", String.class, bounced)).isEqualTo("PROCESSED"); // süresi dolmamış

        // karşılıksız çek: sevk edilmemiş sipariş iptal, sevk edilmiş sipariş kalır
        jdbc.update("update store_cheque_submissions set status = 'RECEIVED', check_note_id = 987001 where channel_order_id = ?", bounced);
        jdbc.update("update store_cheque_submissions set status = 'RECEIVED', check_note_id = 987002 where channel_order_id = ?", shipped);
        jdbc.update("insert into store_shipments (company_id, channel_order_id, carrier, tracking_no) values (1, ?, 'MNG', 'T1')", shipped);
        cheques.onCheckBounced(new com.serp.service.CheckBouncedEvent(COMPANY, 987001L));
        cheques.onCheckBounced(new com.serp.service.CheckBouncedEvent(COMPANY, 987002L));
        assertThat(jdbc.queryForObject("select status from channel_orders where id = ?", String.class, bounced)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select status from channel_orders where id = ?", String.class, shipped)).isEqualTo("PROCESSED");
    }

    @Test
    void ordererOverLimit_goesToAdminApproval_thenOrderIsPlacedOnRequestersBehalf() throws Exception {
        setup();
        String admin = account("ADMIN");
        String orderer = account("ORDERER");
        Long ordererId = jdbc.queryForObject("select id from storefront_accounts where storefront_id = ? and dealer_role = 'ORDERER'", Long.class, sfId);
        Long adminId = jdbc.queryForObject("select id from storefront_accounts where storefront_id = ? and dealer_role = 'ADMIN'", Long.class, sfId);

        // limit yönetimi: yalnız sipariş verene, pozitif
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> dealerUsers.setOrderLimit(COMPANY, adminId, ordererId, java.math.BigDecimal.ZERO));
        assertThat(dealerUsers.setOrderLimit(COMPANY, adminId, ordererId, new java.math.BigDecimal("100")).orderLimit()).isEqualByComparingTo("100.00");

        em.flush(); // JPA ile yazılan limit, JDBC okumadan önce görünür olsun
        addToCart(orderer, 2); // 240 TL > 100
        Map<String, Object> req = Map.of("idempotencyKey", "ap-1", "deliveryMethod", "PICKUP", "paymentMethod", "BANK_TRANSFER");
        mvc.perform(as(orderer, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(req))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVAL_REQUIRED"));
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();
        mvc.perform(as(orderer, get("/api/store/cart"))).andExpect(jsonPath("$.lines").isEmpty());
        mvc.perform(as(orderer, get("/api/store/approvals"))).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("PENDING"));
        Long approvalId = jdbc.queryForObject("select id from store_order_approvals where storefront_id = ?", Long.class, sfId);

        // sipariş veren kendi isteğini onaylayamaz
        mvc.perform(as(orderer, post("/api/store/approvals/" + approvalId + "/approve"))).andExpect(status().is4xxClientError());
        // ret için neden zorunlu
        mvc.perform(as(admin, post("/api/store/approvals/" + approvalId + "/reject")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());

        mvc.perform(as(admin, post("/api/store/approvals/" + approvalId + "/approve"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.orderNo").exists());
        assertThat(jdbc.queryForObject("select account_id from channel_orders where storefront_id = ?", Long.class, sfId)).isEqualTo(ordererId); // sipariş veren adına
        mvc.perform(as(admin, post("/api/store/approvals/" + approvalId + "/approve"))).andExpect(status().is4xxClientError()); // ikinci onay yok

        // limit altı sipariş doğrudan verilir; yönetici hiç onaya takılmaz
        addToCart(orderer, 0 + 1); // 120 TL > 100 → yine onay; limiti kaldır
        dealerUsers.setOrderLimit(COMPANY, adminId, ordererId, null);
        em.flush();
        em.clear();
        Map<String, Object> req2 = Map.of("idempotencyKey", "ap-2", "deliveryMethod", "PICKUP", "paymentMethod", "BANK_TRANSFER");
        mvc.perform(as(orderer, post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(req2))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAYMENT_PENDING"));
    }
}
