package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import com.serp.service.StorefrontService;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S5a - sepet: üyelik şartı, sunucu fiyatı (KDV), miktar toplama/güncelleme/silme, stok sınırı, tükenen ürün uyarısı, süre dolumu. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreCartTest {

    private static final Long COMPANY = 1L;

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService content;
    @Autowired ProductRepository productRepository;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired jakarta.persistence.EntityManager em;

    private long seq = System.nanoTime() % 100000;

    private String host;
    private String token;

    private void shop() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S5A-" + (seq++));
        d.setName("Sepet");
        d.setStorefrontType("B2C");
        d.setDomain("sepet" + (seq++) + ".example.com");
        d.setStockDisplay("NONE");
        d.setOutOfStockAction("CLOSE_SALE");
        StorefrontDto c = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
        host = c.getDomain();
        var sf = em.find(com.serp.domain.storefront.Storefront.class, c.getId());
        var acc = accounts.createAccount(sf, "B2C_MEMBER", null, "sepet" + (seq++) + "@ornek.com", "Mavi-Kedi-Yuruyor-91", "Uye", null, "ACTIVE");
        em.flush();
        token = accounts.login(c.getId(), acc.getEmail(), "Mavi-Kedi-Yuruyor-91").rawToken();
        em.flush();
    }

    private Product publish(String name, String price, String stock) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S5A-" + (seq++));
        p.setProductName(name);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(price));
        p.setPurchasePrice(new BigDecimal(price));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal(stock));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(true);
        p = productRepository.saveAndFlush(p);
        var sfId = em.createQuery("select s.id from Storefront s where s.domain = :d", Long.class).setParameter("d", host).getSingleResult();
        content.createProduct(COMPANY, new ProductEntryDto(null, sfId, p.getId(), null, null, null, null, null, "Kısa", "Uzun", null, null, 0, true, null));
        em.flush();
        return p;
    }

    private String slugOf(Product p) {
        return (String) em.createNativeQuery("select slug from storefront_products where product_id = :p").setParameter("p", p.getId()).getSingleResult();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder auth(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b) {
        return b.header("X-Store-Host", host).header("Authorization", "Bearer " + token);
    }

    @Test
    void cartRequiresLogin() throws Exception {
        shop();
        mvc.perform(get("/api/store/cart").header("X-Store-Host", host)).andExpect(status().isUnauthorized());
    }

    @Test
    void addUpdateRemove_priceIsServerSideWithVat() throws Exception {
        shop();
        Product p = publish("Tişört", "100.00", "50");
        String slug = slugOf(p);
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":2}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].quantity").value(2)).andExpect(jsonPath("$.net").value(200.0)).andExpect(jsonPath("$.vat").value(40.0))
                .andExpect(jsonPath("$.gross").value(240.0)).andExpect(jsonPath("$.checkoutAllowed").value(true));
        // aynı ürün tekrar eklenince miktar toplanır
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":1}"))
                .andExpect(jsonPath("$.lines[0].quantity").value(3)).andExpect(jsonPath("$.gross").value(360.0));
        mvc.perform(auth(put("/api/store/cart/items/" + slug)).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}")).andExpect(jsonPath("$.lines[0].quantity").value(5));
        mvc.perform(auth(delete("/api/store/cart/items/" + slug))).andExpect(status().isOk()).andExpect(jsonPath("$.lines").isEmpty()).andExpect(jsonPath("$.checkoutAllowed").value(false));
    }

    @Test
    void stockLimit_rejectsOverQuantity_andInvalidQuantity() throws Exception {
        shop();
        Product p = publish("Az", "10.00", "3");
        String slug = slugOf(p);
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":4}")).andExpect(status().is4xxClientError());
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":-1}")).andExpect(status().is4xxClientError());
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines").isEmpty());
    }

    @Test
    void stockDroppingAfterAdd_flagsLineAndBlocksCheckout() throws Exception {
        shop();
        Product p = publish("Tükenecek", "10.00", "5");
        String slug = slugOf(p);
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":2}")).andExpect(status().isOk());
        p.setCurrentStock(BigDecimal.ZERO);
        productRepository.saveAndFlush(p);
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines[0].issue").value("Ürün tükendi.")).andExpect(jsonPath("$.checkoutAllowed").value(false))
                .andExpect(jsonPath("$.warnings[0]").exists());
    }

    @Test
    void zeroPricedProduct_isNotSellable() throws Exception {
        shop();
        Product p = publish("Fiyatsız", "0.00", "5");
        String slug = slugOf(p);
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":1}")).andExpect(status().isOk());
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines[0].issue").value("Bu ürünün fiyatı belirlenemedi.")).andExpect(jsonPath("$.checkoutAllowed").value(false));
    }

    @Test
    void productInInactiveCategory_isFlaggedInCart_andCannotBeAddedAgain() throws Exception {
        shop();
        var sfId = em.createQuery("select s.id from Storefront s where s.domain = :d", Long.class).setParameter("d", host).getSingleResult();
        var cat = content.createCategory(COMPANY, new StorefrontCatalogService.CategoryDto(null, sfId, null, "Kat", null, 0, true));
        Product p = publish("Kategorili", "10.00", "5");
        em.createNativeQuery("update storefront_products set category_id = :c where product_id = :p").setParameter("c", cat.id()).setParameter("p", p.getId()).executeUpdate();
        String slug = slugOf(p);
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":1}")).andExpect(status().isOk());
        content.updateCategory(COMPANY, cat.id(), new StorefrontCatalogService.CategoryDto(cat.id(), sfId, null, "Kat", cat.slug(), 0, false));
        em.flush();
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines[0].issue").value("Ürün artık satışta değil.")).andExpect(jsonPath("$.checkoutAllowed").value(false));
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":1}")).andExpect(status().is4xxClientError());
    }

    @Test
    void expiredCart_isEmptied() throws Exception {
        shop();
        Product p = publish("Eski", "10.00", "5");
        String slug = slugOf(p);
        mvc.perform(auth(post("/api/store/cart/items")).contentType(MediaType.APPLICATION_JSON).content("{\"slug\":\"" + slug + "\",\"quantity\":1}")).andExpect(status().isOk());
        em.createNativeQuery("update store_carts set expires_at = now() - interval '1 day'").executeUpdate();
        mvc.perform(auth(get("/api/store/cart"))).andExpect(jsonPath("$.lines").isEmpty());
        assertThat(true).isTrue();
    }
}
