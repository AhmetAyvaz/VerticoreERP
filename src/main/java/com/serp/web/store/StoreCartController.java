package com.serp.web.store;

import com.serp.service.StoreCartService;
import com.serp.service.StoreCartService.Cart;
import com.serp.service.StoreListService;
import com.serp.service.StoreListService.Favorite;
import com.serp.service.StoreListService.LineInput;
import com.serp.service.StoreListService.LineResult;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** bkz. Faz S / S5a - sepet uçları. Üyelik zorunludur (misafir sepeti yok); tutarlar hep sunucuda hesaplanır, istemci yalnız ürün + miktar gönderir. */
@RestController
@RequestMapping("/api/store/cart")
public class StoreCartController {

    public record QuantityBody(String slug, BigDecimal quantity) {}

    public record QuantityOnly(BigDecimal quantity) {}

    private final StoreContextResolver resolver;
    private final StoreRateLimiter limiter;
    private final StoreCartService cart;
    private final StoreListService lists;

    public StoreCartController(StoreContextResolver resolver, StoreRateLimiter limiter, StoreCartService cart, StoreListService lists) {
        this.lists = lists;
        this.resolver = resolver;
        this.limiter = limiter;
        this.cart = cart;
    }

    @GetMapping
    public Cart get(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        return cart.get(c.storefront(), c.principal());
    }

    @PostMapping("/items")
    public Cart add(HttpServletRequest req, @RequestBody QuantityBody b) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "cart", 120);
        return cart.add(c.storefront(), c.principal(), b.slug(), b.quantity());
    }

    @PutMapping("/items/{slug}")
    public Cart update(HttpServletRequest req, @PathVariable String slug, @RequestBody QuantityOnly b) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "cart", 120);
        return cart.update(c.storefront(), c.principal(), slug, b.quantity());
    }

    @DeleteMapping("/items/{slug}")
    public Cart remove(HttpServletRequest req, @PathVariable String slug) {
        StoreContext c = resolver.resolve(req, true, false);
        return cart.remove(c.storefront(), c.principal(), slug);
    }

    public record BulkBody(List<LineInput> lines) {}

    /** Hızlı sipariş: stok kodu/ürün adresi + adet satırları; satır satır sonuç (kısmi başarı). */
    @PostMapping("/bulk")
    public List<LineResult> bulk(HttpServletRequest req, @RequestBody BulkBody body) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "cart-bulk", 20);
        return lists.bulkAdd(c.storefront(), c.principal(), body.lines());
    }

    @PostMapping("/reorder/{orderNo}")
    public List<LineResult> reorder(HttpServletRequest req, @PathVariable String orderNo) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "cart-bulk", 20);
        return lists.reorder(c.storefront(), c.principal(), orderNo);
    }

    @GetMapping("/favorites")
    public List<Favorite> favorites(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        return lists.favorites(c.storefront(), c.principal());
    }

    @PutMapping("/favorites/{slug}")
    public Map<String, Object> addFavorite(HttpServletRequest req, @PathVariable String slug) {
        StoreContext c = resolver.resolve(req, true, false);
        limiter.check(c, "favorite", 60);
        lists.setFavorite(c.storefront(), c.principal(), slug, true);
        return Map.of("ok", true);
    }

    @DeleteMapping("/favorites/{slug}")
    public Map<String, Object> removeFavorite(HttpServletRequest req, @PathVariable String slug) {
        StoreContext c = resolver.resolve(req, true, false);
        lists.setFavorite(c.storefront(), c.principal(), slug, false);
        return Map.of("ok", true);
    }

    @DeleteMapping
    public Map<String, Object> clear(HttpServletRequest req) {
        StoreContext c = resolver.resolve(req, true, false);
        cart.clear(c.storefront(), c.principal());
        return Map.of("ok", true);
    }
}
