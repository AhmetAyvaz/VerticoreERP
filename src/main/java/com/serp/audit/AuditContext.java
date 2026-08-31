package com.serp.audit;

import com.serp.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * bkz. PROGRESS madde 115 (Denetim İzi - Full Data Diff) - {@link HibernateAuditListener}'in
 * bir mutasyon anında "kim / nereden / hangi sayfadan" bilgisini toplaması için. Ayrı bir
 * ThreadLocal/filter GEREKMEZ: bilgi zaten {@link org.springframework.security.core.context.SecurityContextHolder}
 * (kimlik) ve {@link RequestContextHolder} (HTTP isteği) içinde mevcuttur - flush, controller
 * transaction'ı içinde (aynı thread) gerçekleştiğinden her ikisi de doludur. Async/zamanlanmış
 * flush'larda alanlar null döner (log yine yazılır, yalnızca aktör bilgisi eksik).
 */
public final class AuditContext {

    private AuditContext() {}

    public record Info(Long userId, Long companyId, String ipAddress, String userAgent, String page) {}

    public static Info current() {
        Long userId = null;
        Long companyId = null;
        try {
            var principal = CurrentUser.get();
            userId = principal.userId();
            companyId = principal.companyId();
        } catch (RuntimeException ignored) {
            // kimlik doğrulanmamış (login öncesi vb.) veya request thread'i değil
        }

        String ip = null;
        String ua = null;
        String page = null;
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            ip = clientIp(req);
            ua = req.getHeader("User-Agent");
            page = req.getMethod() + " " + req.getRequestURI();
        }
        return new Info(userId, companyId, ip, ua, page);
    }

    private static String clientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return req.getRemoteAddr();
    }
}
