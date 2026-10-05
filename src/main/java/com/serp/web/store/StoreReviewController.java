package com.serp.web.store;

import com.serp.service.StoreReviewService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S9a - yorum yazma (giriş şart; satın alma kuralı servis katmanında). Yayınlanmış yorumlar ürün detayıyla birlikte döner. */
@RestController
@RequestMapping("/api/store/products")
public class StoreReviewController {

    public record ReviewBody(int rating, String title, String body) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StoreReviewService reviews;

    public StoreReviewController(StoreContextResolver resolver, StoreRateLimiter limiter, StoreReviewService reviews) {
        this.resolver = resolver;
        this.limiter = limiter;
        this.reviews = reviews;
    }

    @PostMapping("/{slug}/reviews")
    public Map<String, Object> submit(HttpServletRequest req, @PathVariable String slug, @RequestBody ReviewBody b) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "review", 10);
        reviews.submit(c.storefront(), c.principal(), slug, b.rating(), b.title(), b.body());
        return Map.of("ok", true, "message", "Yorumunuz alındı; onaylandıktan sonra yayınlanacaktır.");
    }
}
