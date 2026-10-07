package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.service.StorefrontCatalogService.BulkPublishRequest;
import com.serp.service.StorefrontCatalogService.BulkResult;
import com.serp.service.StorefrontCatalogService.CategoryDto;
import com.serp.service.StorefrontCatalogService.PageDto;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S2c - vitrin ürünleri, kategorileri, içerik sayfaları. */
@SpringBootTest
@Transactional
class StorefrontCatalogServiceTest {

    private static final Long COMPANY = 1L;
    private static final Long OTHER = 666L;

    @Autowired StorefrontCatalogService catalog;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired StorefrontService storefronts;
    @Autowired ProductRepository productRepository;

    private long seq = System.nanoTime() % 100000;

    @org.junit.jupiter.api.BeforeEach
    void allowStorefrontTypes() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
    }

    @Test
    void slugify_transliteratesTurkishLettersAndIsLocaleIndependent() {
        assertThat(StorefrontCatalogService.slugify("Kırmızı İpek Şal & Çanta (XL)")).isEqualTo("kirmizi-ipek-sal-canta-xl");
        assertThat(StorefrontCatalogService.slugify("  --  ")).isEmpty();
        assertThat(StorefrontCatalogService.slugify("a".repeat(150))).hasSize(100);
    }

    @Test
    void newStorefront_getsRequiredLegalPageSlots_thatCannotBeDeletedOrPublishedEmpty() {
        StorefrontDto b2c = storefront("B2C");
        StorefrontDto b2b = storefront("B2B");

        List<PageDto> c = catalog.listPages(COMPANY, b2c.getId());
        assertThat(c).extracting(PageDto::pageType).containsExactly("LEGAL_PRIVACY", "LEGAL_DISTANCE_SALES", "LEGAL_RETURNS",
                "LEGAL_COOKIES", "LEGAL_TERMS");
        assertThat(c).allSatisfy(p -> assertThat(p.isRequired()).isTrue());
        assertThat(catalog.listPages(COMPANY, b2b.getId())).extracting(PageDto::pageType)
                .containsExactly("LEGAL_PRIVACY", "LEGAL_COOKIES", "LEGAL_TERMS");

        PageDto privacy = c.get(0);
        assertThatThrownBy(() -> catalog.deletePage(COMPANY, privacy.id())).hasMessageContaining("Zorunlu");
        assertThatThrownBy(() -> catalog.updatePage(COMPANY, privacy.id(), page(b2c, "LEGAL_PRIVACY", privacy.slug(), privacy.title(), null, true)))
                .hasMessageContaining("boş");
        assertThatThrownBy(() -> catalog.updatePage(COMPANY, privacy.id(), page(b2c, "LEGAL_PRIVACY", "baska-adres", privacy.title(), "metin", false)))
                .hasMessageContaining("değiştirilemez");
        PageDto published = catalog.updatePage(COMPANY, privacy.id(), page(b2c, "LEGAL_PRIVACY", privacy.slug(), privacy.title(), "Aydınlatma metni", true));
        assertThat(published.isPublished()).isTrue();

        assertThatThrownBy(() -> catalog.createPage(COMPANY, page(b2c, "LEGAL_RETURNS", "x", "İade", "m", false))).hasMessageContaining("Hukuki");
        PageDto about = catalog.createPage(COMPANY, page(b2c, "ABOUT", null, "Hakkımızda", "Biz kimiz", true));
        assertThat(about.slug()).isEqualTo("hakkimizda");
        catalog.deletePage(COMPANY, about.id());
    }

    @Test
    void listProducts_carriesErpStats_andAllowedTypesFollowEntitlements() {
        StorefrontDto sf = storefront("B2C");
        CategoryDto c = catalog.createCategory(COMPANY, cat(sf, null, "Filmaşin", null));
        Product erp = erp("İstatistik", "GIYIM", true);
        catalog.createProduct(COMPANY, entry(sf, erp, null, c.id(), true));
        ProductEntryDto row = catalog.listProducts(COMPANY, sf.getId()).get(0);
        assertThat(row.categoryName()).isEqualTo("Filmaşin");
        assertThat(row.salesPrice()).isEqualByComparingTo("10");
        assertThat(row.imageCount()).isZero();
        assertThat(row.availableStock()).isEqualByComparingTo("0");
        assertThat(catalog.publishedProductsUnder(COMPANY, c.id())).isEqualTo(1);

        entitlements.setAllowedStorefrontTypes(COMPANY, false, true);
        assertThat(storefronts.allowedTypes(COMPANY)).containsExactly("B2C");
    }

    @Test
    void productEntry_defaultsFromErp_uniqueSlugs_andGuards() {
        StorefrontDto sf = storefront("B2C");
        Product erp = erp("Kırmızı Tişört", "GIYIM", true);
        Product erp2 = erp("Kırmızı Tişört", "GIYIM", true);

        ProductEntryDto a = catalog.createProduct(COMPANY, entry(sf, erp, null, null, true));
        ProductEntryDto b = catalog.createProduct(COMPANY, entry(sf, erp2, null, null, false));
        assertThat(a.slug()).isEqualTo("kirmizi-tisort");
        assertThat(b.slug()).isEqualTo("kirmizi-tisort-2");
        assertThat(a.displayName()).isEqualTo("Kırmızı Tişört");
        assertThat(a.productCode()).isEqualTo(erp.getStockCode());
        assertThat(catalog.listProducts(COMPANY, sf.getId())).extracting(ProductEntryDto::id).containsExactly(a.id(), b.id());

        assertThatThrownBy(() -> catalog.createProduct(COMPANY, entry(sf, erp, null, null, true))).hasMessageContaining("zaten tanımlı");
        assertThatThrownBy(() -> catalog.updateProduct(COMPANY, b.id(), entry(sf, erp2, "kirmizi-tisort", null, false)))
                .hasMessageContaining("kullanılıyor");
        assertThatThrownBy(() -> catalog.updateProduct(COMPANY, b.id(), entry(sf, erp2, "Büyük Harf!", null, false)))
                .hasMessageContaining("küçük harf");

        Product passive = erp("Pasif Ürün", "GIYIM", false);
        assertThatThrownBy(() -> catalog.createProduct(COMPANY, entry(sf, passive, null, null, true))).hasMessageContaining("Pasif");
        assertThat(catalog.createProduct(COMPANY, entry(sf, passive, null, null, false)).isPublished()).isFalse();

        Product foreign = erpFor(OTHER, "Yabancı", "GIYIM", true);
        assertThatThrownBy(() -> catalog.createProduct(COMPANY, entry(sf, foreign, null, null, false))).hasMessageContaining("Ürün bulunamadı");

        ProductEntryDto stale = new ProductEntryDto(b.id(), sf.getId(), erp2.getId(), null, null, null, null, "Yeni ad", null, null, null, null,
                0, false, b.version() + 9);
        assertThatThrownBy(() -> catalog.updateProduct(COMPANY, b.id(), stale)).hasMessageContaining("değiştirilmiş");
    }

    @Test
    void bulkPublish_createsAndPublishesByFilter_isIdempotent_andRequiresAFilter() {
        StorefrontDto sf = storefront("B2C");
        String type = "TIP" + seq;
        Product p1 = erp("Toplu Bir", type, true);
        Product p2 = erp("Toplu İki", type, true);
        erp("Başka Tür", "BASKA", true);
        erp("Toplu Pasif", type, false);
        catalog.createProduct(COMPANY, entry(sf, p2, null, null, false)); // zaten var ama yayında değil

        BulkResult r = catalog.bulkPublish(COMPANY, new BulkPublishRequest(sf.getId(), type, null, null));
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.published()).isEqualTo(1);
        assertThat(catalog.listProducts(COMPANY, sf.getId())).allSatisfy(e -> assertThat(e.isPublished()).isTrue());
        assertThat(catalog.listProducts(COMPANY, sf.getId())).extracting(ProductEntryDto::productId).containsExactlyInAnyOrder(p1.getId(), p2.getId());

        BulkResult again = catalog.bulkPublish(COMPANY, new BulkPublishRequest(sf.getId(), type, null, null));
        assertThat(again).isEqualTo(new BulkResult(0, 0, 2));
        assertThatThrownBy(() -> catalog.bulkPublish(COMPANY, new BulkPublishRequest(sf.getId(), null, null, null))).hasMessageContaining("süzgeci");
    }

    @Test
    void categories_formATree_rejectCyclesAndCrossStorefrontParents_andProtectUsedOnes() {
        StorefrontDto sf = storefront("B2C");
        StorefrontDto other = storefront("B2C");
        CategoryDto root = catalog.createCategory(COMPANY, cat(sf, null, "Giyim", null));
        CategoryDto child = catalog.createCategory(COMPANY, cat(sf, root.id(), "Erkek Giyim", null));
        assertThat(child.slug()).isEqualTo("erkek-giyim");

        assertThatThrownBy(() -> catalog.updateCategory(COMPANY, root.id(), cat(sf, child.id(), "Giyim", null))).hasMessageContaining("kendi alt");
        assertThatThrownBy(() -> catalog.createCategory(COMPANY, cat(other, root.id(), "Çapraz", null))).hasMessageContaining("aynı vitrine");
        assertThatThrownBy(() -> catalog.createCategory(COMPANY, cat(sf, null, "Yine Giyim", "giyim"))).hasMessageContaining("kullanılıyor");
        assertThatThrownBy(() -> catalog.deleteCategory(COMPANY, root.id())).hasMessageContaining("silinemez");

        Product erp = erp("Kategorili", "GIYIM", true);
        ProductEntryDto withCat = catalog.createProduct(COMPANY, entry(sf, erp, null, child.id(), false));
        assertThat(withCat.categoryId()).isEqualTo(child.id());
        assertThatThrownBy(() -> catalog.deleteCategory(COMPANY, child.id())).hasMessageContaining("silinemez");
        CategoryDto foreignCat = catalog.createCategory(COMPANY, cat(other, null, "Başka Vitrin Kategorisi", null));
        Product erp2 = erp("Yanlış Kategori", "GIYIM", true);
        assertThatThrownBy(() -> catalog.createProduct(COMPANY, entry(sf, erp2, null, foreignCat.id(), false))).hasMessageContaining("kategorisi bulunamadı");

        catalog.deleteProduct(COMPANY, withCat.id());
        catalog.deleteCategory(COMPANY, child.id());
        catalog.deleteCategory(COMPANY, root.id());
    }

    @Test
    void otherCompany_cannotSeeOrChangeAnything() {
        StorefrontDto sf = storefront("B2C");
        Product erp = erp("Gizli Ürün", "GIYIM", true);
        ProductEntryDto entry = catalog.createProduct(COMPANY, entry(sf, erp, null, null, false));
        CategoryDto cat = catalog.createCategory(COMPANY, cat(sf, null, "Gizli Kategori", null));
        PageDto page = catalog.listPages(COMPANY, sf.getId()).get(0);

        assertThatThrownBy(() -> catalog.listProducts(OTHER, sf.getId())).hasMessageContaining("Vitrin bulunamadı");
        assertThatThrownBy(() -> catalog.listCategories(OTHER, sf.getId())).hasMessageContaining("Vitrin bulunamadı");
        assertThatThrownBy(() -> catalog.listPages(OTHER, sf.getId())).hasMessageContaining("Vitrin bulunamadı");
        assertThatThrownBy(() -> catalog.updateProduct(OTHER, entry.id(), entry)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> catalog.deleteProduct(OTHER, entry.id())).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> catalog.updateCategory(OTHER, cat.id(), cat)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> catalog.deleteCategory(OTHER, cat.id())).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> catalog.updatePage(OTHER, page.id(), page)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> catalog.bulkPublish(OTHER, new BulkPublishRequest(sf.getId(), "GIYIM", null, null))).hasMessageContaining("Vitrin bulunamadı");
    }

    private StorefrontDto storefront(String type) {
        StorefrontDto d = new StorefrontDto();
        d.setCode("S2C-" + (seq++));
        d.setName("Katalog Test Vitrini");
        d.setStorefrontType(type);
        return storefronts.create(COMPANY, d);
    }

    private Product erp(String name, String type, boolean active) {
        return erpFor(COMPANY, name, type, active);
    }

    private Product erpFor(Long companyId, String name, String type, boolean active) {
        Product p = new Product();
        p.setCompanyId(companyId);
        p.setStockCode("S2C-" + (seq++));
        p.setProductName(name);
        p.setProductType(type);
        p.setUnit("ADET");
        p.setSalesPrice(BigDecimal.TEN);
        p.setPurchasePrice(BigDecimal.TEN);
        p.setCurrentStock(BigDecimal.ZERO);
        p.setIsActive(active);
        return productRepository.saveAndFlush(p);
    }

    private static ProductEntryDto entry(StorefrontDto sf, Product erp, String slug, Long categoryId, boolean publish) {
        return new ProductEntryDto(null, sf.getId(), erp.getId(), null, null, categoryId, slug, null, null, null, null, null, 0, publish, null);
    }

    private static CategoryDto cat(StorefrontDto sf, Long parentId, String name, String slug) {
        return new CategoryDto(null, sf.getId(), parentId, name, slug, 0, true);
    }

    private static PageDto page(StorefrontDto sf, String type, String slug, String title, String body, boolean publish) {
        return new PageDto(null, sf.getId(), type, slug, title, body, publish, true, null, null);
    }
}
