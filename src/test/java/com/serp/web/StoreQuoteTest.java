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
}
