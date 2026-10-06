package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.repository.ProductRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.CompanyEntitlementService;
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

/** bkz. Faz S / S5b - adres defteri + sipariş: kapıda ödemede ERP siparişi/fiyat kilidi/rezerv, havalede bekleme, idempotency, geçersiz istekler. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreCheckoutTest {

    private static final Long COMPANY = 1L;
    private static final String SALES_BY_CHANNEL = "select count(*) from sales_orders where company_id = 1 and source_channel = 'B2C' and channel_order_no in (select channel_order_no from channel_orders where storefront_id = ?)";

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService content;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouses;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.serp.service.ChannelOrderService channelOrders;
    @Autowired com.serp.service.StoreOrderProcessor processor;
    @Autowired com.serp.service.StoreShipmentService shipments;
    @Autowired com.serp.service.StoreReturnService returns;
    @Autowired com.serp.service.StoreNotificationService notifications;
    @Autowired com.serp.service.StoreReviewService reviewService;
    @Autowired com.serp.service.StoreStockAlertService stockAlerts;
    @Autowired com.serp.service.StoreReportService reportService;
    @Autowired com.serp.service.StoreInvoiceService invoiceService;
    @Autowired com.serp.service.StoreTransferHoldService transferHold;
    @Autowired com.serp.service.StoreTransferMatchService transferMatch;
    @Autowired com.serp.repository.CashBankAccountRepository cashBankAccounts;
    @Autowired com.serp.service.StoreCatalogService catalogService;
    @org.springframework.boot.test.mock.mockito.MockBean com.serp.service.integration.IntegrationConfigService integrationConfigs;
    @org.springframework.boot.test.mock.mockito.MockBean com.serp.service.EmailService emailService;
    @org.springframework.boot.test.mock.mockito.MockBean com.serp.service.SmsGateway smsGateway;
    @Autowired com.serp.repository.CustomerRepository customerRepository;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;
    private String host;
    private String token;
    private Long sfId;
    private Long warehouseId;

    private void shop() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        if (customerRepository.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(COMPANY).isEmpty()) {
            var retail = new com.serp.domain.sales.Customer();
            retail.setCompanyId(COMPANY);
            retail.setCustomerCode("S5B-NT-" + (seq++));
            retail.setCompanyName("Nihai Tüketici");
            retail.setRetailDefault(true);
            customerRepository.saveAndFlush(retail);
        }
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("Vitrin Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouses.saveAndFlush(w);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S5B-" + (seq++));
        d.setName("Checkout");
        d.setStorefrontType("B2C");
        d.setDomain("co" + (seq++) + ".example.com");
        d.setStockDisplay("NONE");
        d.setOutOfStockAction("CLOSE_SALE");
        d.setWarehouseId(w.getId());
        StorefrontDto c = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
        sfId = c.getId();
        warehouseId = w.getId();
        host = c.getDomain();
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var acc = accounts.createAccount(sf, "B2C_MEMBER", null, "co" + (seq++) + "@ornek.com", "Mavi-Kedi-Yuruyor-91", "Ayşe Yılmaz", "05321234567", "ACTIVE");
        em.flush();
        token = accounts.login(sfId, acc.getEmail(), "Mavi-Kedi-Yuruyor-91").rawToken();
        em.flush();
    }

    private Product publish(String price, String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S5B-" + (seq++));
        p.setProductName("Ürün " + seq);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(price));
        p.setPurchasePrice(new BigDecimal(price));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal(stock));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        p = productRepository.saveAndFlush(p);
        jdbc.update("insert into warehouse_stock (company_id, product_id, warehouse_id, quantity) values (?, ?, ?, ?)", COMPANY, p.getId(), warehouseId, new BigDecimal(stock));
        content.createProduct(COMPANY, new ProductEntryDto(null, sfId, p.getId(), null, null, null, null, null, "Kısa", "Uzun", null, null, 0, true, null));
        em.flush();
        return p;
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b) {
        return b.header("X-Store-Host", host).header("Authorization", "Bearer " + token);
    }

    private String json(Object o) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(o);
    }

    private void addToCart(Product p, int qty) throws Exception {
        String slug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", p.getId()).getSingleResult();
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("slug", slug, "quantity", qty)))).andExpect(status().isOk());
    }

    private long addAddress() throws Exception {
        String body = mvc.perform(auth(post("/api/store/addresses")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", "Ev", "fullName", "Ayşe Yılmaz",
                "phone", "0532 123 45 67", "city", "Ankara", "district", "Çankaya", "addressLine", "Atatürk Bulvarı No:1")))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).get("id").asLong();
    }

    private String checkoutBody(String key, String delivery, Long addressId, String method) throws Exception {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("idempotencyKey", key);
        m.put("deliveryMethod", delivery);
        m.put("addressId", addressId);
        m.put("paymentMethod", method);
        return json(m);
    }

    /** B2C'de ödeme havaleyle başlar: ödemeyi onaylayıp ERP siparişini üretir (eski kapıda ödeme yolunun yerine). */
    private void placeErpOrder(String key, String delivery, Long addressId) throws Exception {
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody(key, delivery, addressId, "BANK_TRANSFER"))).andExpect(status().isOk());
        approveAndProcessLatest();
    }

    private void approveAndProcessLatest() {
        em.flush();
        Long id = jdbc.queryForObject("select id from channel_orders where storefront_id = ? order by id desc limit 1", Long.class, sfId);
        channelOrders.approvePayment(COMPANY, id, null);
        processor.process(COMPANY, id);
        em.flush();
    }

    @Test
    void addressBook_validatesAndIsPrivateToAccount() throws Exception {
        shop();
        long id = addAddress();
        mvc.perform(auth(get("/api/store/addresses"))).andExpect(jsonPath("$[0].city").value("Ankara"));
        mvc.perform(auth(post("/api/store/addresses")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", "Eksik", "fullName", "A", "phone", "abc",
                "city", "X", "district", "Y", "addressLine", "Z")))).andExpect(status().is4xxClientError());
        mvc.perform(auth(delete("/api/store/addresses/" + id))).andExpect(status().isOk());
        mvc.perform(auth(get("/api/store/addresses"))).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void paidTransfer_createsLockedErpOrder_reservesStock_clearsCart_andIsIdempotent() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 2);
        long addr = addAddress();
        String body = checkoutBody("key-1", "SHIPMENT", addr, "BANK_TRANSFER");
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING")).andExpect(jsonPath("$.net").value(200.0)).andExpect(jsonPath("$.total").value(240.0))
                .andExpect(jsonPath("$.orderNo").exists()).andExpect(jsonPath("$.payload").doesNotExist());
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines").isEmpty());
        assertThat(jdbc.queryForObject(SALES_BY_CHANNEL, Integer.class, sfId)).isZero(); // ödeme gelmeden ERP siparişi yok
        approveAndProcessLatest();

        // aynı anahtarla tekrar: yeni sipariş yok
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(SALES_BY_CHANNEL, Integer.class, sfId)).isEqualTo(1);

        Map<String, Object> so = jdbc.queryForMap("select * from sales_orders where company_id = 1 and channel_order_no in (select channel_order_no from channel_orders where storefront_id = ?)", sfId);
        assertThat(so.get("price_locked_at")).isNotNull();
        assertThat(so.get("status")).isEqualTo("APPROVED");
        assertThat(so.get("ship_to_city")).isEqualTo("Ankara");
        assertThat(so.get("payment_method")).isEqualTo("BANK_TRANSFER");
        assertThat((BigDecimal) so.get("grand_total")).isEqualByComparingTo("240.00");
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select account_id from channel_orders where storefront_id = ?", Long.class, sfId)).isNotNull();
    }

    @Test
    void bankTransfer_waitsForPayment_withoutErpOrderOrReservation() throws Exception {
        shop();
        Product p = publish("50.00", "10");
        addToCart(p, 1);
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("k2", "PICKUP", null, "BANK_TRANSFER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAYMENT_PENDING")).andExpect(jsonPath("$.paymentStatus").value("PENDING"));
        assertThat(jdbc.queryForObject(SALES_BY_CHANNEL, Integer.class, sfId)).isZero();
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("0");
    }

    @Test
    void bankTransfer_holdsStorefrontStockWhilePending_andExpiresAfterHoldDays() throws Exception {
        shop();
        Product p = publish("50.00", "10");
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        addToCart(p, 3);
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("hold1", "PICKUP", null, "BANK_TRANSFER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAYMENT_PENDING"));
        em.flush();
        assertThat(catalogService.available(sf, p)).isEqualByComparingTo("7"); // 10 - 3 ödeme bekleyen
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("0"); // ERP rezervi yok

        // süre dolmadı: iptal yok
        transferHold.expireOverdue();
        assertThat(jdbc.queryForObject("select status from channel_orders where storefront_id = ?", String.class, sfId)).isEqualTo("PAYMENT_PENDING");
        jdbc.update("update channel_orders set created_at = now() - interval '5 days' where storefront_id = ?", sfId);
        assertThat(transferHold.expireOverdue()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("select status from channel_orders where storefront_id = ?", String.class, sfId)).isEqualTo("CANCELLED");
        assertThat(catalogService.available(sf, p)).isEqualByComparingTo("10"); // stok serbest
        mvc.perform(auth(get("/api/store/orders"))).andExpect(jsonPath("$[0].statusText").value("İptal edildi"));
    }

    @Test
    void bankStatement_autoMatchesByOrderNoAndExactAmount_booksCollection_andLeavesMismatchesUnmatched() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1); // 120 TL
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("m1", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
        addToCart(p, 2); // 240 TL
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("m2", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
        String no1 = jdbc.queryForObject("select channel_order_no from channel_orders where storefront_id = ? and grand_total = 120", String.class, sfId);
        String no2 = jdbc.queryForObject("select channel_order_no from channel_orders where storefront_id = ? and grand_total = 240", String.class, sfId);

        var bank = new com.serp.domain.finance.CashBankAccount();
        bank.setCompanyId(COMPANY);
        bank.setAccountName("Havale Test Banka " + (seq++));
        bank.setAccountType(com.serp.domain.finance.AccountType.BANKA);
        bank.setCurrency("TRY");
        bank.setAccountCode("102.01");
        bank = cashBankAccounts.saveAndFlush(bank);
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new com.serp.security.AuthenticatedPrincipal(1L, COMPANY, "havale.test", com.serp.domain.user.UserRole.ADMIN, 0L), "x", List.of()));

        String csv = "Tarih;Açıklama;Gönderen;Tutar\n"
                + "06.10.2026;" + no1.toLowerCase().replace("-", " ") + ";AYŞE YILMAZ;120,00\n" // açıklamada boşluk/küçük harf: yine eşleşir
                + "06.10.2026;" + no2 + ";MEHMET KAYA;200,00\n" // sipariş no var ama tutar farklı
                + "06.10.2026;KİRA ÖDEMESİ;ŞİRKET X;5.000,00\n" // sipariş no yok
                + "06.10.2026;Çıkan işlem;Z;-50,00\n"; // borç hareketi alınmaz
        var res = transferMatch.importStatement(COMPANY, bank.getId(), 1L, "ekstre.csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(res.total()).isEqualTo(3);
        assertThat(res.imported()).isEqualTo(3);
        assertThat(res.matched()).isEqualTo(1);
        assertThat(res.unmatched()).isEqualTo(2);

        assertThat(jdbc.queryForObject("select status from channel_orders where channel_order_no = ? and company_id = 1", String.class, no1)).isEqualTo("PROCESSED");
        assertThat(jdbc.queryForObject("select count(*) from sales_orders where company_id = 1 and channel_order_no = ?", Integer.class, no1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payments where company_id = 1 and reference_no = ? and payment_type = 'TAHSILAT'", Integer.class, no1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select current_balance from cash_bank_accounts where id = ?", BigDecimal.class, bank.getId())).isEqualByComparingTo("120.00");
        assertThat(jdbc.queryForObject("select status from channel_orders where channel_order_no = ? and company_id = 1", String.class, no2)).isEqualTo("PAYMENT_PENDING");
        var unmatched = transferMatch.lines(COMPANY, "UNMATCHED");
        assertThat(unmatched).extracting(l -> l.note()).anyMatch(n -> n != null && n.contains("tutar"));
        assertThat(transferMatch.lines(COMPANY, "MATCHED")).anyMatch(l -> no1.equals(l.channelOrderNo()) && "AUTO".equals(l.matchMethod()));

        // aynı ekstre yeniden yüklenirse çift işlenmez
        var again = transferMatch.importStatement(COMPANY, bank.getId(), 1L, "ekstre.csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(again.imported()).isZero();
        assertThat(again.duplicates()).isEqualTo(3);

        // tutar farklı satır elle eşleştirilemez; yok sayma nedeni zorunlu
        Long mismatchLine = unmatched.stream().filter(l -> l.description() != null && l.description().contains(no2)).findFirst().orElseThrow().id();
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> transferMatch.match(COMPANY, mismatchLine, jdbc.queryForObject("select id from channel_orders where channel_order_no = ? and company_id = 1", Long.class, no2), 1L, "MANUAL"));
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> transferMatch.ignore(COMPANY, mismatchLine, " ", 1L));
        transferMatch.ignore(COMPANY, mismatchLine, "Fark iade edilecek", 1L);
        assertThat(transferMatch.lines(COMPANY, "IGNORED")).hasSize(1);
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void paidOrderWithoutEnoughStock_underBlockPolicy_staysDraftAsStockWaiting_thenApprovesOnRetry() throws Exception {
        shop();
        Product p = publish("100.00", "5");
        addToCart(p, 3);
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("sw1", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
        em.flush();
        jdbc.update("update system_parameters set param_value = 'BLOCK' where company_id = 1 and param_key = 'INV_ALLOW_NEGATIVE_STOCK'");
        jdbc.update("update products set current_stock = 1 where id = ?", p.getId()); // para gelene kadar stok eridi
        em.clear();
        Long id = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        channelOrders.approvePayment(COMPANY, id, null);
        var waiting = processor.process(COMPANY, id);
        assertThat(waiting.status()).isEqualTo("STOCK_WAITING");
        assertThat(waiting.salesOrderId()).isNotNull();
        assertThat(waiting.statusReason()).contains("Stok yetersiz");
        assertThat(jdbc.queryForObject("select status from sales_orders where id = ?", String.class, waiting.salesOrderId())).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select payment_status from sales_orders where id = ?", String.class, waiting.salesOrderId())).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("0");

        jdbc.update("update products set current_stock = 10 where id = ?", p.getId()); // stok geldi
        em.clear();
        channelOrders.retry(COMPANY, id, null);
        var done = processor.process(COMPANY, id);
        assertThat(done.status()).isEqualTo("PROCESSED");
        assertThat(done.salesOrderId()).isEqualTo(waiting.salesOrderId()); // aynı taslak onaylandı, ikinci sipariş açılmadı
        assertThat(jdbc.queryForObject("select status from sales_orders where id = ?", String.class, done.salesOrderId())).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject(SALES_BY_CHANNEL, Integer.class, sfId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("3");
    }

    @Test
    void availableStock_subtractsOnlyReservationsOfTheStorefrontWarehouse() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        jdbc.update("update products set qty_reserved = 4 where id = ?", p.getId()); // başka depodaki açık sipariş taahhüdü
        em.clear();
        p = productRepository.findById(p.getId()).orElseThrow();
        assertThat(catalogService.available(sf, p)).isEqualByComparingTo("10"); // bu depoda rezerv yok

        addToCart(p, 3);
        placeErpOrder("wh1", "PICKUP", null); // vitrin deposunda 3'lük onaylı sipariş: ürün geneli rezerv 7
        em.clear();
        p = productRepository.findById(p.getId()).orElseThrow();
        assertThat(p.getQtyReserved()).isEqualByComparingTo("7");
        assertThat(catalogService.available(sf, p)).isEqualByComparingTo("7"); // 10 - 3 (yalnız bu deponun taahhüdü)
    }

    @Test
    void invalidRequests_areRejected_andNothingIsCreated() throws Exception {
        shop();
        Product p = publish("50.00", "10");
        // boş sepet
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("a", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().is4xxClientError());
        addToCart(p, 1);
        // kart henüz yok (S5c), tanımsız yöntem, adressiz kargo, olmayan adres, geçersiz teslimat
        for (String body : List.of(checkoutBody("b", "PICKUP", null, "CREDIT_CARD"), checkoutBody("c", "PICKUP", null, "ON_ACCOUNT"), checkoutBody("d", "SHIPMENT", null, "BANK_TRANSFER"),
                checkoutBody("e", "SHIPMENT", 999999L, "BANK_TRANSFER"), checkoutBody("f", "TELEPORT", null, "BANK_TRANSFER"), checkoutBody("g", "PICKUP", null, "COD"))) {
            mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().is4xxClientError());
        }
        assertThat(jdbc.queryForObject("select count(*) from channel_orders where storefront_id = ?", Integer.class, sfId)).isZero();
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines[0].quantity").value(1));
    }

    @Test
    void bankTransferApproval_createsErpOrder_andOrderHistoryIsPrivateToOwner() throws Exception {
        shop();
        Product p = publish("50.00", "10");
        addToCart(p, 3);
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("h1", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where storefront_id = ?", String.class, sfId);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);

        mvc.perform(auth(get("/api/store/orders"))).andExpect(jsonPath("$[0].orderNo").value(orderNo)).andExpect(jsonPath("$[0].statusText").value("Ödeme bekleniyor"));
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.lines[0].quantity").value(3)).andExpect(jsonPath("$.summary.total").value(180.0));

        // kurum çalışanı havaleyi onaylar → ERP siparişi
        channelOrders.approvePayment(COMPANY, coId, null);
        var done = processor.process(COMPANY, coId);
        assertThat(done.status()).isEqualTo("PROCESSED");
        assertThat(jdbc.queryForObject("select count(*) from sales_orders where company_id = 1 and channel_order_no = ?", Integer.class, orderNo)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("3");
        assertThat(jdbc.queryForObject("select grand_total from sales_orders where company_id = 1 and channel_order_no = ?", BigDecimal.class, orderNo)).isEqualByComparingTo("180.00");

        // başka bir üye bu siparişi göremez
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var other = accounts.createAccount(sf, "B2C_MEMBER", null, "diger" + (seq++) + "@ornek.com", "Mavi-Kedi-Yuruyor-91", "Baska Uye", null, "ACTIVE");
        em.flush();
        String otherToken = accounts.login(sfId, other.getEmail(), "Mavi-Kedi-Yuruyor-91").rawToken();
        em.flush();
        mvc.perform(get("/api/store/orders/" + orderNo).header("X-Store-Host", host).header("Authorization", "Bearer " + otherToken)).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/store/orders").header("X-Store-Host", host).header("Authorization", "Bearer " + otherToken)).andExpect(jsonPath("$").isEmpty());
    }

    private void rules(String ratesJson, String freeThreshold) {
        em.flush();
        jdbc.update("update storefronts set shipping_rates_json = ?, free_shipping_threshold = ?::numeric where id = ?", ratesJson, freeThreshold, sfId);
        em.clear();
    }

    private String quoteBody(String delivery, Long addressId, String method) throws Exception {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("deliveryMethod", delivery);
        m.put("addressId", addressId);
        m.put("paymentMethod", method);
        return json(m);
    }

    @Test
    void shippingFee_cityOverridesAllCities_freeThresholdAndPickupAreFree_andTotalsMatchOrder() throws Exception {
        shop();
        Product p = publish("10.00", "50");
        jdbc.update("update products set desi = 2 where id = ?", p.getId());
        rules("[{\"city\":null,\"maxDesi\":5,\"fee\":30},{\"city\":null,\"maxDesi\":50,\"fee\":90},{\"city\":\"ankara\",\"maxDesi\":5,\"fee\":20},{\"city\":\"Ankara\",\"maxDesi\":10,\"fee\":40}]",
                "500");
        long addr = addAddress(); // Ankara
        addToCart(p, 2); // desi 4, KDV dahil 24
        mvc.perform(auth(post("/api/store/checkout/quote")).contentType(MediaType.APPLICATION_JSON).content(quoteBody("SHIPMENT", addr, "BANK_TRANSFER")))
                .andExpect(jsonPath("$.shippingFee").value(20.0)).andExpect(jsonPath("$.total").value(44.0));
        mvc.perform(auth(post("/api/store/checkout/quote")).contentType(MediaType.APPLICATION_JSON).content(quoteBody("PICKUP", null, "BANK_TRANSFER")))
                .andExpect(jsonPath("$.shippingFee").value(0.0)).andExpect(jsonPath("$.total").value(24.0));

        addToCart(p, 1); // desi 6 → Ankara'da 10'luk basamak
        mvc.perform(auth(post("/api/store/checkout/quote")).contentType(MediaType.APPLICATION_JSON).content(quoteBody("SHIPMENT", addr, "BANK_TRANSFER")))
                .andExpect(jsonPath("$.shippingFee").value(40.0));

        // sipariş: kanal siparişi ve ERP siparişi aynı ücreti taşır, genel toplam = sepet + ücret
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("s1", "SHIPMENT", addr, "BANK_TRANSFER"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.shippingFee").value(40.0)).andExpect(jsonPath("$.total").value(36.0 + 40.0));
        approveAndProcessLatest();
        assertThat(jdbc.queryForObject("select shipping_fee from sales_orders where company_id = 1 and channel_order_no in (select channel_order_no from channel_orders where storefront_id = ?)",
                BigDecimal.class, sfId)).isEqualByComparingTo("40.00");
    }

    @Test
    void shippingRules_freeThresholdAndUnshippable() throws Exception {
        shop();
        Product p = publish("100.00", "50");
        jdbc.update("update products set desi = 30 where id = ?", p.getId());
        rules("[{\"city\":null,\"maxDesi\":10,\"fee\":30}]", "100");
        long addr = addAddress();
        addToCart(p, 1); // KDV dahil 120 ≥ eşik 100 → kargo ücretsiz (desi 30 basamağı aşsa da)
        mvc.perform(auth(post("/api/store/checkout/quote")).contentType(MediaType.APPLICATION_JSON).content(quoteBody("SHIPMENT", addr, "BANK_TRANSFER")))
                .andExpect(jsonPath("$.shippingFee").value(0.0));
        // eşik kalkınca desiyi karşılayan basamak yok → gönderim reddedilir
        rules("[{\"city\":null,\"maxDesi\":10,\"fee\":30}]", null);
        mvc.perform(auth(post("/api/store/checkout/quote")).contentType(MediaType.APPLICATION_JSON).content(quoteBody("SHIPMENT", addr, "BANK_TRANSFER"))).andExpect(status().is4xxClientError());
        mvc.perform(auth(post("/api/store/checkout/quote")).contentType(MediaType.APPLICATION_JSON).content(quoteBody("PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
    }

    @Test
    void rateTableValidation_andTurkishCityFolding() {
        assertThat(com.serp.service.StoreShippingService.fold("İstanbul")).isEqualTo(com.serp.service.StoreShippingService.fold("istanbul"));
        assertThat(com.serp.service.StoreShippingService.fold("Şanlıurfa")).isEqualTo("sanliurfa");
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> com.serp.service.StoreShippingService.validatedJson(
                List.of(new com.serp.service.StoreShippingService.Rate(null, BigDecimal.ZERO, BigDecimal.TEN))));
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> com.serp.service.StoreShippingService.validatedJson(
                List.of(new com.serp.service.StoreShippingService.Rate("Ankara", BigDecimal.ONE, BigDecimal.TEN), new com.serp.service.StoreShippingService.Rate("ankara", BigDecimal.ONE, BigDecimal.ONE))));
    }

    @Test
    void shipment_trackingVisibleToCustomer_andDeliveredShipmentIsImmutable() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1);
        long addr = addAddress();
        placeErpOrder("sh1", "SHIPMENT", addr);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where id = ?", String.class, coId);

        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> shipments.save(COMPANY, coId, "MNG", "T1", "javascript:alert(1)", null));
        var sh = shipments.save(COMPANY, coId, "MNG Kargo", "TRK123", "https://takip.example.com/TRK123", null);
        assertThat(sh.status()).isEqualTo("SHIPPED");
        assertThat(jdbc.queryForObject("select shipping_carrier from sales_orders where company_id = 1 and channel_order_no = ?", String.class, orderNo)).isEqualTo("MNG Kargo");

        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.shipment.carrier").value("MNG Kargo")).andExpect(jsonPath("$.shipment.trackingNo").value("TRK123"));

        shipments.setStatus(COMPANY, coId, "DELIVERED");
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> shipments.save(COMPANY, coId, "Baska", null, null, null)); // teslim edilmiş değişmez
    }

    @Test
    void pickupOrder_cannotGetShipment() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1);
        placeErpOrder("sh2", "PICKUP", null);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> shipments.save(COMPANY, coId, "MNG", null, null, null));
    }

    @Test
    void customerCancel_releasesReservation_blocksAfterShipment_andIsOwnerOnly() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 2);
        long addr = addAddress();
        placeErpOrder("c1", "SHIPMENT", addr);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where id = ?", String.class, coId);
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("2");
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.cancellable").value(true));

        // başka üye iptal edemez
        var sf = em.find(com.serp.domain.storefront.Storefront.class, sfId);
        var other = accounts.createAccount(sf, "B2C_MEMBER", null, "iptal" + (seq++) + "@ornek.com", "Mavi-Kedi-Yuruyor-91", "Baska Uye", null, "ACTIVE");
        em.flush();
        String otherToken = accounts.login(sfId, other.getEmail(), "Mavi-Kedi-Yuruyor-91").rawToken();
        em.flush();
        mvc.perform(post("/api/store/orders/" + orderNo + "/cancel").header("X-Store-Host", host).header("Authorization", "Bearer " + otherToken).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().is4xxClientError());

        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/cancel")).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Vazgeçtim\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(jdbc.queryForObject("select status from sales_orders where company_id = 1 and channel_order_no = ?", String.class, orderNo)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("0");
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.cancellable").value(false));
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/cancel")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());

        // kargoya verilmiş sipariş iptal edilemez
        addToCart(p, 1);
        placeErpOrder("c2", "SHIPMENT", addr);
        Long coId2 = jdbc.queryForObject("select id from channel_orders where storefront_id = ? and status = 'PROCESSED'", Long.class, sfId);
        String orderNo2 = jdbc.queryForObject("select channel_order_no from channel_orders where id = ?", String.class, coId2);
        shipments.save(COMPANY, coId2, "MNG", "T1", null, null);
        mvc.perform(auth(post("/api/store/orders/" + orderNo2 + "/cancel")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());
        mvc.perform(auth(get("/api/store/orders/" + orderNo2))).andExpect(jsonPath("$.cancellable").value(false));
    }

    private long addAddressIn(String city) throws Exception {
        String body = mvc.perform(auth(post("/api/store/addresses")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("title", "Yeni", "fullName", "Ayşe Yılmaz",
                "phone", "0532 123 45 67", "city", city, "district", "Merkez", "addressLine", "Cadde 5")))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).get("id").asLong();
    }

    @Test
    void addressChange_sameCityOnly_andNotAfterShipment() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1);
        long addr = addAddress(); // Ankara
        placeErpOrder("a1", "SHIPMENT", addr);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where id = ?", String.class, coId);

        long ankara2 = addAddressIn("ankara");
        long izmir = addAddressIn("İzmir");
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/address")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("addressId", ankara2)))).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select ship_to_address from sales_orders where company_id = 1 and channel_order_no = ?", String.class, orderNo)).isEqualTo("Cadde 5");
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.shipTo.addressLine").value("Cadde 5"));
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/address")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("addressId", izmir)))).andExpect(status().is4xxClientError());

        shipments.save(COMPANY, coId, "MNG", null, null, null);
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/address")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("addressId", ankara2)))).andExpect(status().is4xxClientError());
    }

    @Test
    void returnRequest_withinWithdrawalWindow_decisionAndRefund() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1);
        long addr = addAddress();
        placeErpOrder("r1", "SHIPMENT", addr);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where id = ?", String.class, coId);
        String reasonBody = json(Map.of("reason", "Beğenmedim"));

        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/return")).contentType(MediaType.APPLICATION_JSON).content(reasonBody)).andExpect(status().is4xxClientError()); // teslim edilmedi
        shipments.save(COMPANY, coId, "MNG", null, null, null);
        shipments.setStatus(COMPANY, coId, "DELIVERED");
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.returnable").value(true));

        // süre dolmuş
        jdbc.update("update store_shipments set delivered_at = now() - interval '20 days' where channel_order_id = ?", coId);
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/return")).contentType(MediaType.APPLICATION_JSON).content(reasonBody)).andExpect(status().is4xxClientError());
        jdbc.update("update store_shipments set delivered_at = now() - interval '3 days' where channel_order_id = ?", coId);

        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/return")).contentType(MediaType.APPLICATION_JSON).content(reasonBody)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REQUESTED"));
        mvc.perform(auth(post("/api/store/orders/" + orderNo + "/return")).contentType(MediaType.APPLICATION_JSON).content(reasonBody)).andExpect(status().is4xxClientError()); // tek aktif talep
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.returnable").value(false)).andExpect(jsonPath("$.returnStatus").value("REQUESTED"));

        Long reqId = returns.list(COMPANY, "REQUESTED").stream().filter(r -> r.orderNo().equals(orderNo)).findFirst().orElseThrow().id();
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> returns.refund(COMPANY, reqId)); // onaysız geri ödeme yok
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> returns.decide(COMPANY, reqId, false, " ", null)); // ret nedeni zorunlu
        returns.decide(COMPANY, reqId, true, null, null);
        // iade deposu tanımlıysa ürün önce oraya girer (maliyet etkisiz IADE_GIRIS)
        Warehouse retWh = new Warehouse();
        retWh.setCompanyId(COMPANY);
        retWh.setWarehouseName("İade Deposu " + (seq++));
        retWh.setWarehouseType(WarehouseType.FIXED);
        retWh = warehouses.saveAndFlush(retWh);
        jdbc.update("update storefronts set return_warehouse_id = ? where id = ?", retWh.getId(), sfId);
        em.flush();
        em.clear();
        var done = returns.refund(COMPANY, reqId);
        assertThat(jdbc.queryForObject("select quantity from warehouse_stock where product_id = ? and warehouse_id = ?", BigDecimal.class, p.getId(), retWh.getId())).isEqualByComparingTo("1");
        assertThat(jdbc.queryForObject("select count(*) from stock_movements where product_id = ? and warehouse_id = ? and movement_type = 'IADE_GIRIS'", Integer.class, p.getId(), retWh.getId())).isEqualTo(1);
        assertThat(done.status()).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("select payment_status from channel_orders where id = ?", String.class, coId)).isEqualTo("REFUNDED");
    }

    @Test
    void notifications_emailAlways_smsOnlyToVerifiedPhone_transactionalWording() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1);
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("n1", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where id = ?", String.class, coId);

        notifications.sendNow(COMPANY, coId, "PLACED");
        org.mockito.Mockito.verify(emailService).send(org.mockito.ArgumentMatchers.eq(COMPANY), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.contains(orderNo),
                org.mockito.ArgumentMatchers.contains("Havale"));
        org.mockito.Mockito.verifyNoInteractions(smsGateway); // telefon doğrulanmamış

        jdbc.update("update storefront_accounts set phone_verified_at = now() where storefront_id = ?", sfId);
        notifications.sendNow(COMPANY, coId, "CANCELLED");
        org.mockito.Mockito.verify(smsGateway).send(org.mockito.ArgumentMatchers.eq(COMPANY), org.mockito.ArgumentMatchers.eq("905321234567"), org.mockito.ArgumentMatchers.contains("iptal"));

        assertThat(com.serp.service.StoreNotificationService.text("BILINMEYEN", "X", null, "TRY", "RECEIVED", null, null)).isNull();
        assertThat(com.serp.service.StoreNotificationService.digits("0532 123 45 67")).isEqualTo("905321234567");
        assertThat(com.serp.service.StoreNotificationService.digits("123")).isNull();
    }

    @Test
    void quickOrder_partialSuccess_reorder_andFavorites() throws Exception {
        shop();
        Product a = publish("100.00", "10");
        Product b = publish("50.00", "1"); // stoğu 1
        String codeA = a.getStockCode();
        String codeB = b.getStockCode();
        String body = json(Map.of("lines", List.of(Map.of("sku", codeA, "quantity", 2), Map.of("sku", codeB, "quantity", 5), Map.of("sku", "YOK-KOD", "quantity", 1))));
        mvc.perform(auth(post("/api/store/cart/bulk")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ok").value(true)).andExpect(jsonPath("$[1].ok").value(false)).andExpect(jsonPath("$[1].message").exists()).andExpect(jsonPath("$[2].ok").value(false));
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines.length()").value(1)).andExpect(jsonPath("$.lines[0].quantity").value(2));

        // sipariş ver, sonra tekrar sipariş: aynı satırlar sepete gelir
        placeErpOrder("q1", "PICKUP", null);
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where storefront_id = ?", String.class, sfId);
        mvc.perform(auth(post("/api/store/cart/reorder/" + orderNo))).andExpect(status().isOk()).andExpect(jsonPath("$[0].ok").value(true));
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines[0].quantity").value(2));

        String slug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", a.getId()).getSingleResult();
        mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/store/cart/favorites/" + slug))).andExpect(status().isOk());
        mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/store/cart/favorites/" + slug))).andExpect(status().isOk()); // tekrar: çift kayıt yok
        mvc.perform(auth(get("/api/store/cart/favorites"))).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].slug").value(slug));
        mvc.perform(auth(delete("/api/store/cart/favorites/" + slug))).andExpect(status().isOk());
        mvc.perform(auth(get("/api/store/cart/favorites"))).andExpect(jsonPath("$").isEmpty());
        mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/store/cart/favorites/yok-boyle-urun"))).andExpect(status().is4xxClientError());
    }

    @Test
    void reviews_onlyBuyers_moderated_andSummarisedOnProductDetail() throws Exception {
        shop();
        Product bought = publish("100.00", "10");
        Product other = publish("50.00", "10");
        String boughtSlug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", bought.getId()).getSingleResult();
        String otherSlug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", other.getId()).getSingleResult();
        String review = json(Map.of("rating", 5, "title", "Harika", "body", "Çok memnun kaldım"));

        // satın almadan yorum yazılamaz
        mvc.perform(auth(post("/api/store/products/" + boughtSlug + "/reviews")).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().is4xxClientError());

        addToCart(bought, 1);
        placeErpOrder("rv1", "PICKUP", null);
        mvc.perform(auth(post("/api/store/products/" + otherSlug + "/reviews")).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().is4xxClientError()); // başka ürün
        mvc.perform(auth(post("/api/store/products/" + boughtSlug + "/reviews")).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("rating", 9, "body", "x")))).andExpect(status().is4xxClientError()); // geçersiz puan
        mvc.perform(auth(post("/api/store/products/" + boughtSlug + "/reviews")).contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isOk());

        // onaya kadar yayınlanmaz
        mvc.perform(auth(get("/api/store/products/" + boughtSlug))).andExpect(jsonPath("$.reviews.count").value(0));
        Long id = reviewService.list(COMPANY, "PENDING").stream().filter(r -> r.productName() != null).findFirst().orElseThrow().id();
        reviewService.moderate(COMPANY, id, true);
        mvc.perform(auth(get("/api/store/products/" + boughtSlug))).andExpect(jsonPath("$.reviews.count").value(1)).andExpect(jsonPath("$.reviews.average").value(5.0))
                .andExpect(jsonPath("$.reviews.items[0].author").value("Ayşe Y.")).andExpect(jsonPath("$.reviews.items[0].body").value("Çok memnun kaldım"));

        // düzenleme tekrar onaya düşer, ikinci satır oluşmaz
        mvc.perform(auth(post("/api/store/products/" + boughtSlug + "/reviews")).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("rating", 3, "body", "Fikrim değişti")))).andExpect(status().isOk());
        mvc.perform(auth(get("/api/store/products/" + boughtSlug))).andExpect(jsonPath("$.reviews.count").value(0));
        assertThat(jdbc.queryForObject("select count(*) from store_reviews where company_id = 1 and account_id in (select id from storefront_accounts where storefront_id = ?)", Integer.class, sfId)).isEqualTo(1);
    }

    @Test
    void stockAlert_subscribeThenNotifiedOnceWhenBackInStock() throws Exception {
        shop();
        Product p = publish("100.00", "0"); // tükenmiş
        String slug = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", p.getId()).getSingleResult();
        mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/store/products/" + slug + "/stock-alert"))).andExpect(status().isOk());
        mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/store/products/" + slug + "/stock-alert"))).andExpect(status().isOk()); // tekrar: çift kayıt yok
        assertThat(jdbc.queryForObject("select count(*) from store_stock_alerts where storefront_product_id in (select id from storefront_products where storefront_id = ?)", Integer.class, sfId)).isEqualTo(1);

        assertThat(stockAlerts.process()).isZero(); // hâlâ stokta yok
        jdbc.update("update warehouse_stock set quantity = 5 where product_id = ? and warehouse_id = ?", p.getId(), warehouseId);
        em.clear();
        assertThat(stockAlerts.process()).isEqualTo(1);
        org.mockito.Mockito.verify(emailService).send(org.mockito.ArgumentMatchers.eq(COMPANY), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.contains("tekrar stokta"), org.mockito.ArgumentMatchers.anyString());
        assertThat(stockAlerts.process()).isZero(); // abonelik silindi, ikinci mail yok
    }

    @Test
    void analyticsIds_areValidatedStrictly_andExposedInConfig() throws Exception {
        shop();
        var dto = storefronts.get(COMPANY, sfId);
        dto.setGa4Id("G-ABCD1234");
        dto.setGtmId("GTM-AB12CD");
        dto.setPixelId("1234567890");
        storefronts.update(COMPANY, sfId, dto);
        em.flush();
        em.clear();
        mvc.perform(get("/api/store/config").header("X-Store-Host", host)).andExpect(jsonPath("$.analytics.ga4").value("G-ABCD1234")).andExpect(jsonPath("$.analytics.gtm").value("GTM-AB12CD"))
                .andExpect(jsonPath("$.analytics.pixel").value("1234567890"));
        for (String bad : List.of("G-</script>", "'; alert(1);//", "GTM-ab12")) {
            var d2 = storefronts.get(COMPANY, sfId);
            d2.setGa4Id(bad);
            org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> storefronts.update(COMPANY, sfId, d2));
        }
    }

    @Test
    void alsoBoughtRecommendation_andStoreReport() throws Exception {
        shop();
        Product a = publish("100.00", "50");
        Product b = publish("50.00", "50");
        Product c = publish("10.00", "50");
        // iki siparişte a+b birlikte, birinde a+c: a için öneri b (2) sonra c (1)
        for (String key : List.of("ab1", "ab2")) {
            addToCart(a, 1);
            addToCart(b, 1);
            placeErpOrder(key, "PICKUP", null);
        }
        addToCart(a, 1);
        addToCart(c, 1);
        placeErpOrder("ac1", "PICKUP", null);
        String slugA = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", a.getId()).getSingleResult();
        String slugB = (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", b.getId()).getSingleResult();
        mvc.perform(auth(get("/api/store/products/" + slugA))).andExpect(jsonPath("$.alsoBought.length()").value(2)).andExpect(jsonPath("$.alsoBought[0].slug").value(slugB));

        // rapor: TEST vitrini siparişleri hariç tutulur (vitrin TEST durumunda)
        var testReport = reportService.report(COMPANY, sfId, 30, 24);
        assertThat(testReport.orders()).isZero();
        jdbc.update("update channel_orders set is_test = false where storefront_id = ?", sfId);
        var r = reportService.report(COMPANY, sfId, 30, 24);
        assertThat(r.orders()).isEqualTo(3);
        assertThat(r.revenue()).isEqualByComparingTo("492.00"); // (100+50)*1.2*2 + (100+10)*1.2
        assertThat(r.averageOrder()).isEqualByComparingTo("164.00");
        assertThat(r.byPaymentMethod().get("BANK_TRANSFER")).isEqualTo(3L);
        assertThat(r.topProducts().get(0).revenueNet()).isEqualByComparingTo("300.00"); // en çok satan: a (3 adet x 100)
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> reportService.report(COMPANY, sfId, 0, 24));
        // terk edilmiş sepet: içinde ürün olan ve 24 saattir güncellenmeyen
        addToCart(a, 1);
        jdbc.update("update store_carts set updated_at = now() - interval '2 days' where storefront_id = ?", sfId);
        assertThat(reportService.report(COMPANY, sfId, 30, 24).abandonedCarts()).isEqualTo(1);
    }

    @Test
    void bankTransferShowsConfiguredBankAccounts_onlyWhileAwaitingPayment_andValidatesAccounts() throws Exception {
        shop();
        Long bankId = jdbc.queryForObject("INSERT INTO cash_bank_accounts (company_id, account_name, account_type, currency, bank_name, iban, account_code, current_balance, is_deleted, version) "
                + "VALUES (1, 'Vitrin Hesabı', 'BANKA', 'TRY', 'Test Bankası', 'TR330006100519786457841326', '102.TST' || ?, 0, FALSE, 0) RETURNING id", Long.class, seq++);
        Long cashId = jdbc.queryForObject("INSERT INTO cash_bank_accounts (company_id, account_name, account_type, currency, account_code, current_balance, is_deleted, version) "
                + "VALUES (1, 'Kasa', 'KASA', 'TRY', '100.TST' || ?, 0, FALSE, 0) RETURNING id", Long.class, seq++);
        var dto = storefronts.get(COMPANY, sfId);
        dto.setTransferAccountIds(List.of(cashId)); // kasa ve IBAN'sız: reddedilir
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> storefronts.update(COMPANY, sfId, dto));
        dto.setTransferAccountIds(List.of(bankId));
        storefronts.update(COMPANY, sfId, dto);
        em.flush();
        em.clear();

        Product p = publish("100.00", "10");
        addToCart(p, 1);
        mvc.perform(auth(post("/api/store/checkout")).contentType(MediaType.APPLICATION_JSON).content(checkoutBody("tr1", "PICKUP", null, "BANK_TRANSFER"))).andExpect(status().isOk());
        String orderNo = jdbc.queryForObject("select channel_order_no from channel_orders where storefront_id = ?", String.class, sfId);
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.transferAccounts.length()").value(1)).andExpect(jsonPath("$.transferAccounts[0].iban").value("TR330006100519786457841326"))
                .andExpect(jsonPath("$.transferAccounts[0].reference").value(orderNo));

        // ödeme onaylanınca hesap bilgisi gösterilmez
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        channelOrders.approvePayment(COMPANY, coId, null);
        mvc.perform(auth(get("/api/store/orders/" + orderNo))).andExpect(jsonPath("$.transferAccounts").isEmpty());
    }

    @Test
    void invoiceOnShipment_isOffByDefault_andProducesOnlyADraftWhenEnabled() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 2);
        long addr = addAddress();
        placeErpOrder("iv1", "SHIPMENT", addr);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);
        Long soId = jdbc.queryForObject("select sales_order_id from channel_orders where id = ?", Long.class, coId);
        int before = jdbc.queryForObject("select count(*) from invoices where company_id = 1", Integer.class);

        // varsayılan (NONE): fatura üretilmez - mevcut ERP akışı değişmez
        assertThat(invoiceService.createDraft(COMPANY, coId)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from invoices where company_id = 1", Integer.class)).isEqualTo(before);

        jdbc.update("update storefronts set invoice_moment = 'ON_SHIPMENT' where id = ?", sfId);
        em.clear();
        String no = invoiceService.createDraft(COMPANY, coId);
        assertThat(no).isNotNull();
        Map<String, Object> inv = jdbc.queryForMap("select * from invoices where company_id = 1 and invoice_number = ?", no);
        assertThat(inv.get("status")).isEqualTo("DRAFT"); // onay/stok/cari/GİB çalışanda
        assertThat((BigDecimal) inv.get("grand_total")).isEqualByComparingTo("240.00");
        em.flush();
        assertThat(jdbc.queryForObject("select count(*) from sales_order_invoices where order_id = ?", Integer.class, soId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select qty_reserved from products where id = ?", BigDecimal.class, p.getId())).isEqualByComparingTo("2"); // stok etkisi yok (rezerv aynen)
        assertThat(invoiceService.createDraft(COMPANY, coId)).isNull(); // ikinci kez üretilmez
    }

    @Test
    void carrierAutoShipment_simulatedMng_createsLabelAndTrackingThenSyncsDelivery() throws Exception {
        shop();
        Product p = publish("100.00", "10");
        addToCart(p, 1);
        long addr = addAddress();
        placeErpOrder("cr1", "SHIPMENT", addr);
        Long coId = jdbc.queryForObject("select id from channel_orders where storefront_id = ?", Long.class, sfId);

        // etkin kargo entegrasyonu yok → otomatik gönderi açılamaz, elle gönderi yolu açık kalır
        org.mockito.Mockito.when(integrationConfigs.resolveActive(org.mockito.ArgumentMatchers.eq(COMPANY), org.mockito.ArgumentMatchers.eq(com.serp.domain.integration.IntegrationCategory.KARGO)))
                .thenReturn(java.util.Optional.empty());
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> shipments.autoShip(COMPANY, coId, null));
        assertThat(shipments.availableCarrier(COMPANY)).isEmpty();

        // MNG anahtarı YOK → otomatik SİMÜLASYON (gerçek çağrı yok)
        var ctx = new com.serp.service.integration.IntegrationContext(COMPANY, 1L, com.serp.domain.integration.IntegrationCategory.KARGO, "MNG", true, Map.of());
        org.mockito.Mockito.when(integrationConfigs.resolveActive(org.mockito.ArgumentMatchers.eq(COMPANY), org.mockito.ArgumentMatchers.eq(com.serp.domain.integration.IntegrationCategory.KARGO)))
                .thenReturn(java.util.Optional.of(ctx));
        assertThat(shipments.availableCarrier(COMPANY).orElseThrow().get("simulated")).isEqualTo(true);
        var sh = shipments.autoShip(COMPANY, coId, null);
        assertThat(sh.trackingNo()).startsWith("MNGSIM");
        assertThat(sh.hasLabel()).isTrue();
        assertThat(sh.carrier()).isEqualTo("MNG Kargo");
        assertThat(shipments.label(COMPANY, coId)).isPresent();
        org.junit.jupiter.api.Assertions.assertThrows(com.serp.service.BusinessRuleViolationException.class, () -> shipments.autoShip(COMPANY, coId, null)); // ikinci gönderi yok

        // takip senkronu: simülasyonda 2 dk sonra teslim edilir
        shipments.syncTracking();
        assertThat(shipments.get(COMPANY, coId).orElseThrow().status()).isEqualTo("SHIPPED");
        jdbc.update("update store_shipments set tracking_no = 'MNGSIM1000000000000' where channel_order_id = ?", coId); // eski tarih
        shipments.syncTracking();
        assertThat(shipments.get(COMPANY, coId).orElseThrow().status()).isEqualTo("DELIVERED");
    }
}
