package com.serp.web;

import com.serp.security.CurrentUser;
import com.serp.service.StorefrontCatalogService;
import com.serp.service.StorefrontCatalogService.BulkPublishRequest;
import com.serp.service.StorefrontCatalogService.BulkResult;
import com.serp.service.StorefrontCatalogService.CategoryDto;
import com.serp.service.StorefrontCatalogService.PageDto;
import com.serp.service.StorefrontCatalogService.ProductEntryDto;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S2c - vitrin ürünleri (STOREFRONT.PRODUCTS) ile kategori ve içerik sayfaları (STOREFRONT.CONTENT). */
@RestController
@RequestMapping("/api/storefront")
public class StorefrontCatalogController {

    private final StorefrontCatalogService service;
    private final com.serp.service.StoreReviewService reviews;

    public StorefrontCatalogController(StorefrontCatalogService service, com.serp.service.StoreReviewService reviews) {
        this.service = service;
        this.reviews = reviews;
    }

    private static Long company() {
        return CurrentUser.get().companyId();
    }

    /** Yorum moderasyonu: bekleyen/yayınlanan yorumlar. */
    @GetMapping("/products/reviews")
    public List<com.serp.service.StoreReviewService.Pending> reviews(@RequestParam(required = false) String status) {
        return reviews.list(company(), status);
    }

    @PostMapping("/products/reviews/{id}/moderate")
    public java.util.Map<String, Object> moderate(@org.springframework.web.bind.annotation.PathVariable Long id, @org.springframework.web.bind.annotation.RequestBody java.util.Map<String, String> body) {
        reviews.moderate(company(), id, "APPROVE".equals(body.get("decision")));
        return java.util.Map.of("ok", true);
    }

    @GetMapping("/products")
    public List<ProductEntryDto> products(@RequestParam Long storefrontId) {
        return service.listProducts(company(), storefrontId);
    }

    @PostMapping("/products")
    public ProductEntryDto createProduct(@RequestBody ProductEntryDto body) {
        return service.createProduct(company(), body);
    }

    @PutMapping("/products/{id}")
    public ProductEntryDto updateProduct(@PathVariable Long id, @RequestBody ProductEntryDto body) {
        return service.updateProduct(company(), id, body);
    }

    @DeleteMapping("/products/{id}")
    public void deleteProduct(@PathVariable Long id) {
        service.deleteProduct(company(), id);
    }

    @PostMapping("/products/bulk-publish")
    public BulkResult bulkPublish(@RequestBody BulkPublishRequest body) {
        return service.bulkPublish(company(), body);
    }

    @GetMapping("/categories")
    public List<CategoryDto> categories(@RequestParam Long storefrontId) {
        return service.listCategories(company(), storefrontId);
    }

    @PostMapping("/categories")
    public CategoryDto createCategory(@RequestBody CategoryDto body) {
        return service.createCategory(company(), body);
    }

    @GetMapping("/categories/{id}/impact")
    public java.util.Map<String, Object> categoryImpact(@PathVariable Long id) {
        return java.util.Map.of("publishedProducts", service.publishedProductsUnder(company(), id));
    }

    @PutMapping("/categories/{id}")
    public CategoryDto updateCategory(@PathVariable Long id, @RequestBody CategoryDto body) {
        return service.updateCategory(company(), id, body);
    }

    @DeleteMapping("/categories/{id}")
    public void deleteCategory(@PathVariable Long id) {
        service.deleteCategory(company(), id);
    }

    @GetMapping("/pages")
    public List<PageDto> pages(@RequestParam Long storefrontId) {
        return service.listPages(company(), storefrontId);
    }

    @PostMapping("/pages")
    public PageDto createPage(@RequestBody PageDto body) {
        return service.createPage(company(), body);
    }

    @PutMapping("/pages/{id}")
    public PageDto updatePage(@PathVariable Long id, @RequestBody PageDto body) {
        return service.updatePage(company(), id, body);
    }

    @DeleteMapping("/pages/{id}")
    public void deletePage(@PathVariable Long id) {
        service.deletePage(company(), id);
    }
}
