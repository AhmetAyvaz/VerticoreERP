package com.serp.web.store;

import com.serp.service.StoreCatalogService;
import com.serp.service.StoreCatalogService.Page;
import com.serp.service.StoreCatalogService.Viewer;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * bkz. Faz S / S4b - katalog uçları. B2C katalogu girişsiz gezilir (satın almak için üyelik gerekir); B2B bayi portalında katalog ve fiyat YALNIZ giriş yapmış
 * bayiye açıktır. Görünürlük/fiyat/adet kuralları bayinin carisine göre sunucuda uygulanır.
 */
@RestController
@RequestMapping("/api/store")
public class StoreCatalogController {

    private final StoreContextResolver resolver;
    private final StoreCatalogService catalog;

    public StoreCatalogController(StoreContextResolver resolver, StoreCatalogService catalog) {
        this.resolver = resolver;
        this.catalog = catalog;
    }

    private StoreContext ctx(HttpServletRequest req) {
        StoreContext probe = resolver.resolve(req, false, false);
        return "B2B".equals(probe.storefront().getStorefrontType()) ? resolver.resolve(req, true, false) : probe;
    }

    private static Viewer viewer(StoreContext c) {
        var p = c.principal();
        return new Viewer(p == null ? null : p.customerId(), "B2B".equals(c.storefront().getStorefrontType()));
    }

    /** Herkese açık (B2B'de de): indekslenebilir değilse boş liste. */
    @GetMapping("/sitemap")
    public Map<String, Object> sitemap(HttpServletRequest req) {
        return catalog.sitemap(resolver.resolve(req, false, true).storefront());
    }

    @GetMapping("/categories")
    public List<Map<String, Object>> categories(HttpServletRequest req) {
        return catalog.categoryTree(ctx(req).storefront());
    }

    /** {@code attr=Renk:Kırmızı} (tekrarlanabilir), {@code category=slug}, {@code q=arama}. */
    @GetMapping("/products")
    public Page products(HttpServletRequest req, @RequestParam(required = false) String category, @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> attr, @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "24") int size) {
        StoreContext c = ctx(req);
        return catalog.list(c.storefront(), viewer(c), category, q, attr, page, size);
    }

    @GetMapping("/products/{slug}")
    public Map<String, Object> product(HttpServletRequest req, @PathVariable String slug) {
        StoreContext c = ctx(req);
        return catalog.detail(c.storefront(), viewer(c), slug).orElseThrow(() -> new StoreException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Ürün bulunamadı."));
    }

    @GetMapping("/products/{slug}/images/{index}")
    public ResponseEntity<byte[]> image(HttpServletRequest req, @PathVariable String slug, @PathVariable int index) {
        StoreContext c = ctx(req);
        var img = catalog.image(c.storefront(), slug, index).orElseThrow(() -> new StoreException(HttpStatus.NOT_FOUND, "IMAGE_NOT_FOUND", "Görsel bulunamadı."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(img.getKey())).header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic()).body(img.getValue());
    }
}
