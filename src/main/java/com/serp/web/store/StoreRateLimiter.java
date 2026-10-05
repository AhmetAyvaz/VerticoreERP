package com.serp.web.store;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * bkz. Faz S / S4a - kimlik uçları için basit, bellek içi sabit-pencere oran sınırı (anahtar: vitrin + kova + istemci IP). Tek örnek içindir;
 * çok örnekli/ölçekli sürüm Redis ile S11'de gelir. Hesap kilidi ve SMS günlük sınırları zaten servis katmanında ayrıca vardır.
 */
@Component
public class StoreRateLimiter {

    private static final long WINDOW_MS = 60_000;
    private static final int MAX_KEYS = 50_000;

    private static final class Window {
        final long start;
        final AtomicInteger count = new AtomicInteger();

        Window(long start) {
            this.start = start;
        }
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public void check(StoreContext ctx, String bucket, int perMinute) {
        long now = System.currentTimeMillis();
        if (windows.size() > MAX_KEYS) {
            windows.entrySet().removeIf(e -> now - e.getValue().start > WINDOW_MS);
        }
        String key = ctx.storefrontId() + "|" + bucket + "|" + ctx.clientIp();
        Window w = windows.compute(key, (k, old) -> old == null || now - old.start > WINDOW_MS ? new Window(now) : old);
        if (w.count.incrementAndGet() > perMinute) {
            throw new StoreException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Çok fazla deneme yaptınız; bir dakika sonra tekrar deneyin.");
        }
    }
}
