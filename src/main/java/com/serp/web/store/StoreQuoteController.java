package com.serp.web.store;

import com.serp.service.StoreQuoteService;
import com.serp.service.StoreQuoteService.Quote;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S8c - bayi teklif uçları (rol ve bayi doğrulaması servis katmanında). */
@RestController
@RequestMapping("/api/store/quotes")
public class StoreQuoteController {

    public record NoteBody(String note) {}

    public record MessageBody(String message) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StoreQuoteService quotes;

    public StoreQuoteController(StoreContextResolver resolver, StoreRateLimiter limiter, StoreQuoteService quotes) {
        this.resolver = resolver;
        this.limiter = limiter;
        this.quotes = quotes;
    }

    @PostMapping
    public Map<String, Object> request(HttpServletRequest req, @RequestBody(required = false) NoteBody body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "quote", 10);
        return Map.of("id", quotes.request(c.storefront(), c.principal(), body == null ? null : body.note()));
    }

    @GetMapping
    public List<Quote> list(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        return quotes.list(c.storefront(), c.principal());
    }

    @GetMapping("/{id}")
    public Quote get(HttpServletRequest req, @PathVariable Long id) {
        StoreContext c = resolver.resolve(req, true, false);
        return quotes.get(c.storefront(), c.principal(), id);
    }

    @PostMapping("/{id}/accept")
    public Quote accept(HttpServletRequest req, @PathVariable Long id) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "quote", 10);
        return quotes.accept(c.storefront(), c.principal(), id);
    }

    @PostMapping("/{id}/reject")
    public Quote reject(HttpServletRequest req, @PathVariable Long id) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "quote", 10);
        return quotes.reject(c.storefront(), c.principal(), id);
    }

    @PostMapping("/{id}/counter")
    public Quote counter(HttpServletRequest req, @PathVariable Long id, @RequestBody MessageBody body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "quote", 10);
        return quotes.counter(c.storefront(), c.principal(), id, body.message());
    }
}
