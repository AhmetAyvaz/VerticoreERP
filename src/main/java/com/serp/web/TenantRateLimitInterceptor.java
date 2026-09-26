package com.serp.web;

import com.serp.security.AuthenticatedPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Şirket başına dakikalık istek kotası (gürültülü komşu koruması). Kota boşsa sınırsızdır. Aşımda 429 + Retry-After döner.
 * Kimlik/izleme uçları (/api/auth, /api/activity) ve platform/destek oturumları sayılmaz. Pencere sabit 60 sn'dir.
 */
public class TenantRateLimitInterceptor implements HandlerInterceptor {

    private static final long CACHE_MS = 30_000;

    private record Limit(Integer perMinute, long at) {}

    private static final class Window {
        final long start;
        final AtomicInteger count = new AtomicInteger();

        Window(long start) {
            this.start = start;
        }
    }

    private final JdbcTemplate jdbc;
    private final Map<Long, Limit> limits = new ConcurrentHashMap<>();
    private final Map<Long, Window> windows = new ConcurrentHashMap<>();

    public TenantRateLimitInterceptor(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal p)
                || p.companyId() == null || p.support()) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/auth/") || uri.startsWith("/api/activity/")) {
            return true;
        }
        Integer max = limitOf(p.companyId());
        if (max == null) {
            return true;
        }
        long now = System.currentTimeMillis();
        Window w = windows.compute(p.companyId(), (k, old) -> old == null || now - old.start >= 60_000 ? new Window(now) : old);
        if (w.count.incrementAndGet() <= max) {
            return true;
        }
        long retry = Math.max(1, (60_000 - (now - w.start)) / 1000);
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(retry));
        response.setContentType("application/json;charset=UTF-8");
        String msg = "İstek kotası aşıldı. " + retry + " sn sonra tekrar deneyin.";
        response.getWriter().write("{\"error\":\"" + msg + "\",\"message\":\"" + msg + "\",\"errorCode\":\"RATE_LIMITED\"}");
        return false;
    }

    private Integer limitOf(Long companyId) {
        Limit c = limits.get(companyId);
        if (c != null && System.currentTimeMillis() - c.at() < CACHE_MS) {
            return c.perMinute();
        }
        Integer v = jdbc.query("SELECT rate_limit_per_minute FROM companies WHERE id = ?",
                rs -> rs.next() ? (Integer) rs.getObject(1) : null, companyId);
        limits.put(companyId, new Limit(v, System.currentTimeMillis()));
        return v;
    }
}
