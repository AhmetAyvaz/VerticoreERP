package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductImage;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductImageRepository;
import com.serp.repository.ProductRepository;
import com.serp.service.CompanyEntitlementService;
import com.serp.service.ProductCommerceService;
import com.serp.service.ProductCommerceService.AttributeDto;
import com.serp.service.ProductCommerceService.CommerceDto;
import com.serp.service.ProductCommerceService.RelationDto;
import com.serp.service.StorefrontAccountService;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.CategoryDto;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import com.serp.service.StorefrontService;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S4b - Store API katalog: yayın/etkinlik görünürlüğü, KDV dahil fiyat, stok gösterimi/bitince davranışı, süzgeç/arama/facet, detay (varyant, ilişkili, görsel), B2B giriş şartı. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StoreCatalogTest {

    private static final Long COMPANY = 1L;
    private static final String PNG_1PX = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    @Autowired MockMvc mvc;
    @Autowired StorefrontService storefronts;
    @Autowired StorefrontCatalogService content;
    @Autowired ProductCommerceService commerce;
    @Autowired ProductRepository productRepository;
    @Autowired ProductImageRepository imageRepository;
    @Autowired com.serp.service.ProductImageService imageService;
    @Autowired CustomerRepository customerRepository;
    @Autowired StorefrontAccountService accounts;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired jakarta.persistence.EntityManager em;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    private long seq = System.nanoTime() % 100000;

    private record Shop(StorefrontDto sf, String host) {}

    private Shop shop(String type, String stockDisplay, String outOfStock) {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
        StorefrontDto d = new StorefrontDto();
        d.setCode("S4B-" + (seq++));
        d.setName("Katalog");
        d.setStorefrontType(type);
        d.setDomain("kat" + (seq++) + ".example.com");
        d.setStockDisplay(stockDisplay);
        d.setOutOfStockAction(outOfStock);
        if ("PREORDER".equals(outOfStock)) {
            d.setPreorderLeadDays(10);
        }
        StorefrontDto c = storefronts.create(COMPANY, d);
        storefronts.setStatusByPlatform(COMPANY, c.getId(), "TEST");
        return new Shop(c, c.getDomain());
    }

    private Product product(String name, String price, String stock, boolean active) {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S4B-" + (seq++));
        p.setProductName(name);
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal(price));
        p.setPurchasePrice(new BigDecimal(price));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal(stock));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setIsActive(active);
        return productRepository.saveAndFlush(p);
    }

    private ProductEntryDto publish(Shop s, Product p, Long categoryId, boolean published) {
        return content.createProduct(COMPANY, new ProductEntryDto(null, s.sf().getId(), p.getId(), null, null, categoryId, null, null, "Kısa " + p.getProductName(),
                "Uzun açıklama", null, null, 0, published, null));
    }

    @Test
    void listShowsOnlyPublishedActiveProducts_withVatIncludedPrice_andNoInternalFields() throws Exception {
        Shop s = shop("B2C", "STATUS", "CLOSE_SALE");
        publish(s, product("Kırmızı Tişört", "100.00", "50", true), null, true);
        publish(s, product("Yayında Değil", "10.00", "5", true), null, false);
        Product passive = product("Pasif Ürün", "10.00", "5", true);
        publish(s, passive, null, true);
        passive.setIsActive(false); // yayından sonra ERP'de pasife alınan ürün vitrinden kalkar
        productRepository.saveAndFlush(passive);
        em.flush();

        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].name").value("Kırmızı Tişört"))
                .andExpect(jsonPath("$.items[0].price").value(120.0)).andExpect(jsonPath("$.items[0].vatIncluded").value(true))
                .andExpect(jsonPath("$.items[0].stock").value("IN_STOCK")).andExpect(jsonPath("$.items[0].purchasable").value(true))
                .andExpect(jsonPath("$.items[0]._productId").doesNotExist()).andExpect(jsonPath("$.items[0].stockQuantity").doesNotExist());
    }

    @Test
    void storefrontsWithoutDomain_areResolvedByTempAddressIncludingPort_andPublicUrlSwitchesToDomain() throws Exception {
        Shop b2c = shop("B2C", "STATUS", "CLOSE_SALE");
        Shop b2b = shop("B2B", "STATUS", "CLOSE_SALE");
        jdbc.update("update storefronts set domain = null, temp_address = '10.9.8.7:3100' where id = ?", b2c.sf().getId());
        jdbc.update("update storefronts set domain = null, temp_address = '10.9.8.7:3101' where id = ?", b2b.sf().getId());
        em.clear();
        // aynı IP, farklı port: her adres kendi vitrinine gider
        mvc.perform(get("/api/store/config").header("X-Store-Host", "10.9.8.7:3100")).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("B2C"));
        mvc.perform(get("/api/store/config").header("X-Store-Host", "10.9.8.7:3101")).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("B2B"));
        mvc.perform(get("/api/store/config").header("X-Store-Host", "10.9.8.7:3999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/store/config").header("X-Store-Host", "10.9.8.7")).andExpect(status().isNotFound());
        // açılış adresi: alan adı yokken geçici adres (http), alan adı girilince https
        var s = em.find(com.serp.domain.storefront.Storefront.class, b2c.sf().getId());
        assertThat(s.publicBaseUrl()).isEqualTo("http://10.9.8.7:3100");
        s.setDomain("magaza.firma.com");
        assertThat(s.publicBaseUrl()).isEqualTo("https://magaza.firma.com");
    }

    @Test
    void lowStockThreshold_isParametric() throws Exception {
        Shop s = shop("B2C", "STATUS", "CLOSE_SALE");
        publish(s, product("Orta Stok", "10.00", "20", true), null, true);
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(jsonPath("$.items[0].stock").value("IN_STOCK")); // varsayılan eşik 5
        jdbc.update("update system_parameters set param_value = '50' where company_id = 1 and param_key = 'STORE_LOW_STOCK_THRESHOLD'");
        em.clear();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(jsonPath("$.items[0].stock").value("LOW"));
    }

    @Test
    void outOfStockBehaviours_closeSaleHidePreorder_andStockDisplayModes() throws Exception {
        Shop close = shop("B2C", "QUANTITY", "CLOSE_SALE");
        publish(close, product("Tükenen", "10.00", "0", true), null, true);
        publish(close, product("Az Kalan", "10.00", "3", true), null, true);
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", close.host())).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].purchasable").value(false)).andExpect(jsonPath("$.items[0].stockQuantity").value("0"))
                .andExpect(jsonPath("$.items[1].stockQuantity").value("3"));

        Shop hide = shop("B2C", "STATUS", "HIDE");
        publish(hide, product("Tükenen", "10.00", "0", true), null, true);
        publish(hide, product("Az Kalan", "10.00", "3", true), null, true);
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", hide.host())).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].stock").value("LOW"));

        Shop pre = shop("B2C", "STATUS", "PREORDER");
        publish(pre, product("Tükenen", "10.00", "0", true), null, true);
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", pre.host())).andExpect(jsonPath("$.items[0].purchasable").value(true))
                .andExpect(jsonPath("$.items[0].preorderLeadDays").value(10)).andExpect(jsonPath("$.items[0].stock").value("OUT_OF_STOCK"));
    }

    @Test
    void categoryAttributeAndSearchFilters_withFacets_andPaging() throws Exception {
        Shop s = shop("B2C", "NONE", "CLOSE_SALE");
        CategoryDto root = content.createCategory(COMPANY, new CategoryDto(null, s.sf().getId(), null, "Giyim", null, 0, true));
        CategoryDto child = content.createCategory(COMPANY, new CategoryDto(null, s.sf().getId(), root.id(), "Tişört", null, 0, true));
        Product a = product("Kırmızı Tişört", "100.00", "9", true);
        Product b = product("Mavi Tişört", "100.00", "9", true);
        Product c = product("Çorap", "20.00", "9", true);
        publish(s, a, child.id(), true);
        publish(s, b, child.id(), true);
        publish(s, c, root.id(), true);
        commerce.save(COMPANY, a.getId(), new CommerceDto(null, List.of(new AttributeDto("Renk", "Kırmızı")), List.of()));
        commerce.save(COMPANY, b.getId(), new CommerceDto(null, List.of(new AttributeDto("Renk", "Mavi")), List.of()));
        em.flush();

        mvc.perform(get("/api/store/categories").header("X-Store-Host", s.host())).andExpect(jsonPath("$[0].slug").value("giyim"))
                .andExpect(jsonPath("$[0].children[0].slug").value("tisort"));
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("category", "giyim")).andExpect(jsonPath("$.total").value(3)); // alt kategoriler dahil
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("category", "tisort")).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("category", "yok")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("attr", "renk:mavi")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Mavi Tişört")).andExpect(jsonPath("$.facets.Renk.Mavi").value(1));
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("q", "çorap")).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("q", "%")).andExpect(jsonPath("$.total").value(3)); // joker kaçışlanır
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).param("size", "2").param("page", "2")).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void detail_hasAttributesVariantsRelatedAndImage_andUnpublishedIs404() throws Exception {
        Shop s = shop("B2C", "STATUS", "CLOSE_SALE");
        Product main = product("Ana Ürün", "50.00", "9", true);
        Product variant = product("Ana Ürün XL", "55.00", "9", true);
        Product rel = product("Aksesuar", "5.00", "9", true);
        Product hidden = product("Gizli İlişkili", "5.00", "9", true);
        publish(s, main, null, true);
        publish(s, variant, null, true);
        publish(s, rel, null, true);
        publish(s, hidden, null, false);
        commerce.save(COMPANY, main.getId(), new CommerceDto("AnaGrup", List.of(new AttributeDto("Beden", "M")),
                List.of(new RelationDto(rel.getId(), "COMPLEMENTARY"), new RelationDto(hidden.getId(), "SIMILAR"))));
        commerce.save(COMPANY, variant.getId(), new CommerceDto("AnaGrup", List.of(new AttributeDto("Beden", "XL")), List.of()));
        ProductImage img = new ProductImage();
        img.setCompanyId(COMPANY);
        img.setProductId(main.getId());
        img.setImageDataUri(PNG_1PX);
        img.setIsPrimary(true);
        imageRepository.saveAndFlush(img);
        em.flush();

        mvc.perform(get("/api/store/products/ana-urun").header("X-Store-Host", s.host())).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Uzun açıklama")).andExpect(jsonPath("$.attributes[0].value").value("M"))
                .andExpect(jsonPath("$.variants.length()").value(1)).andExpect(jsonPath("$.variants[0].attributes[0].value").value("XL"))
                .andExpect(jsonPath("$.variants[0].price").value(66.0)).andExpect(jsonPath("$.related.length()").value(1))
                .andExpect(jsonPath("$.related[0].name").value("Aksesuar")).andExpect(jsonPath("$.imageCount").value(1));
        mvc.perform(get("/api/store/products/ana-urun/images/0").header("X-Store-Host", s.host())).andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));
        mvc.perform(get("/api/store/products/ana-urun/images/1").header("X-Store-Host", s.host())).andExpect(status().isNotFound());
        mvc.perform(get("/api/store/products/gizli-iliskili").header("X-Store-Host", s.host())).andExpect(status().isNotFound());
        mvc.perform(get("/api/store/products/yok").header("X-Store-Host", s.host())).andExpect(status().isNotFound());
    }

    @Test
    void detail_exposesOnlyFilledSpecsAndCategory() throws Exception {
        Shop s = shop("B2C", "STATUS", "CLOSE_SALE");
        CategoryDto cat = content.createCategory(COMPANY, new CategoryDto(null, s.sf().getId(), null, "Filmaşin", null, 0, true));
        Product full = product("Dolu Ürün", "50.00", "9", true);
        Long unitId = jdbc.queryForObject("INSERT INTO units (company_id, code, name, unit_no) VALUES (?, ?, ?, ?) RETURNING id", Long.class, COMPANY, "TST-" + seq, "Ton", "TST-" + seq);
        full.setUnitId(unitId);
        full.setNetWeightKg(new BigDecimal("12.500"));
        full.setWidthCm(new BigDecimal("10"));
        full.setHeightCm(new BigDecimal("4.50"));
        full.setLeadTimeDays(3);
        productRepository.saveAndFlush(full);
        Product bare = product("Boş Ürün", "50.00", "9", true);
        bare.setUnit(null);
        productRepository.saveAndFlush(bare);
        publish(s, full, cat.id(), true);
        publish(s, bare, null, true);
        em.flush();

        mvc.perform(get("/api/store/products/dolu-urun").header("X-Store-Host", s.host())).andExpect(status().isOk())
                .andExpect(jsonPath("$.unit").value("Ton")).andExpect(jsonPath("$.weightKg").value("12.5"))
                .andExpect(jsonPath("$.dimensionsCm").value("10 × 4.5")).andExpect(jsonPath("$.leadTimeDays").value(3))
                .andExpect(jsonPath("$.category.name").value("Filmaşin"));
        mvc.perform(get("/api/store/products/bos-urun").header("X-Store-Host", s.host())).andExpect(status().isOk())
                .andExpect(jsonPath("$.unit").doesNotExist()).andExpect(jsonPath("$.weightKg").doesNotExist())
                .andExpect(jsonPath("$.dimensionsCm").doesNotExist()).andExpect(jsonPath("$.category").doesNotExist());
    }

    @Test
    void productImageUpload_acceptsRasterTypesOnly() {
        Product p = product("Görselli", "10.00", "9", true);
        assertThat(imageService.add(COMPANY, p.getId(), PNG_1PX).getProductId()).isEqualTo(p.getId());
        assertThatThrownBy(() -> imageService.add(COMPANY, p.getId(), "data:image/svg+xml;base64,PHN2Zy8+"))
                .isInstanceOf(com.serp.service.BusinessRuleViolationException.class).hasMessageContaining("JPEG");
        assertThatThrownBy(() -> imageService.add(COMPANY, p.getId(), "data:image/png,not-base64"))
                .isInstanceOf(com.serp.service.BusinessRuleViolationException.class);
    }

    @Test
    void inactiveCategory_hidesItsProducts_parentCascades_andUncategorisedStays() throws Exception {
        Shop s = shop("B2C", "STATUS", "CLOSE_SALE");
        Long sfId = s.sf().getId();
        CategoryDto root = content.createCategory(COMPANY, new CategoryDto(null, sfId, null, "Üst", null, 0, true));
        CategoryDto child = content.createCategory(COMPANY, new CategoryDto(null, sfId, root.id(), "Alt", null, 0, true));
        publish(s, product("Alt Ürün", "10.00", "9", true), child.id(), true);
        publish(s, product("Üst Ürün", "10.00", "9", true), root.id(), true);
        publish(s, product("Kategorisiz", "10.00", "9", true), null, true);
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(3));

        content.updateCategory(COMPANY, child.id(), new CategoryDto(child.id(), sfId, root.id(), "Alt", child.slug(), 0, false));
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/store/products/alt-urun").header("X-Store-Host", s.host())).andExpect(status().isNotFound());

        content.updateCategory(COMPANY, root.id(), new CategoryDto(root.id(), sfId, null, "Üst", root.slug(), 0, false));
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Kategorisiz"));

        content.updateCategory(COMPANY, root.id(), new CategoryDto(root.id(), sfId, null, "Üst", root.slug(), 0, true));
        content.updateCategory(COMPANY, child.id(), new CategoryDto(child.id(), sfId, root.id(), "Alt", child.slug(), 0, true));
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void sitemap_isOnlyForLiveB2cStores_andListsPublishedUrlsOnly() throws Exception {
        Shop s = shop("B2C", "NONE", "CLOSE_SALE");
        publish(s, product("Yayında", "10.00", "5", true), null, true);
        publish(s, product("Taslak", "10.00", "5", true), null, false);
        em.flush();
        mvc.perform(get("/api/store/sitemap").header("X-Store-Host", s.host())).andExpect(status().isOk()).andExpect(jsonPath("$.indexable").value(false))
                .andExpect(jsonPath("$.products.length()").value(0)); // test modunda indekslenmez

        storefronts.setStatusByPlatform(COMPANY, s.sf().getId(), "LIVE");
        em.flush();
        mvc.perform(get("/api/store/sitemap").header("X-Store-Host", s.host())).andExpect(jsonPath("$.indexable").value(true))
                .andExpect(jsonPath("$.products.length()").value(1)).andExpect(jsonPath("$.products[0]").value("yayinda"));

        Shop b2b = shop("B2B", "NONE", "CLOSE_SALE");
        storefronts.setStatusByPlatform(COMPANY, b2b.sf().getId(), "LIVE");
        em.flush();
        mvc.perform(get("/api/store/sitemap").header("X-Store-Host", b2b.host())).andExpect(jsonPath("$.indexable").value(false));
    }

    @Test
    void b2bCatalogRequiresLogin_andPricesAreForTheLoggedInDealer() throws Exception {
        Shop s = shop("B2B", "QUANTITY", "CLOSE_SALE");
        publish(s, product("Bayi Ürünü", "100.00", "30", true), null, true);
        em.flush();
        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/store/categories").header("X-Store-Host", s.host())).andExpect(status().isUnauthorized());

        Customer dealer = new Customer();
        dealer.setCompanyId(COMPANY);
        dealer.setCustomerCode("S4B-C-" + (seq++));
        dealer.setCompanyName("Bayi");
        customerRepository.saveAndFlush(dealer);
        var sfEntity = em.find(com.serp.domain.storefront.Storefront.class, s.sf().getId());
        var acc = accounts.createAccount(sfEntity, "B2B_USER", "ORDERER", "bayi" + (seq++) + "@ornek.com", "Mavi-Kedi-Yuruyor-91", "Bayi", null, "ACTIVE");
        acc.setCustomerId(dealer.getId());
        em.flush();
        String token = accounts.login(s.sf().getId(), acc.getEmail(), "Mavi-Kedi-Yuruyor-91").rawToken();
        em.flush();

        mvc.perform(get("/api/store/products").header("X-Store-Host", s.host()).header("Authorization", "Bearer " + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].price").value(100.0)) // B2B varsayılan KDV hariç
                .andExpect(jsonPath("$.items[0].vatIncluded").value(false)).andExpect(jsonPath("$.items[0].stockQuantity").value("30"));
        assertThat(true).isTrue();
    }

    @Test
    void search_exactFirst_thenTypoTolerantFallback_rankedBySimilarity() throws Exception {
        Shop s = shop("B2C", "NONE", "CLOSE_SALE");
        publish(s, product("Çelik Hasır", "100.00", "9", true), null, true);
        publish(s, product("Demir Boru", "50.00", "9", true), null, true);
        publish(s, product("Alüminyum Profil", "70.00", "9", true), null, true);
        em.flush();

        // tam eşleşme (Türkçe katlamalı) önce gelir
        mvc.perform(get("/api/store/products?q=celik").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].name").value("Çelik Hasır"));
        // yazım hatası: tam eşleşme yok → bulanık yedek
        mvc.perform(get("/api/store/products?q=demr boru").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].name").value("Demir Boru"));
        mvc.perform(get("/api/store/products?q=alumnyum").header("X-Store-Host", s.host())).andExpect(jsonPath("$.items[0].name").value("Alüminyum Profil"));
        // alakasız sorgu sonuç vermez; çok kısa sorguda bulanık arama devreye girmez
        mvc.perform(get("/api/store/products?q=xyzqwk").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/store/products?q=zz").header("X-Store-Host", s.host())).andExpect(jsonPath("$.total").value(0));
    }
}
