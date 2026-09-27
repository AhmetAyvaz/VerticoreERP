package com.serp.web;

import com.serp.domain.audit.AuditSeverity;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Destek oturumunda (platform yöneticisinin şirket adına girişi) yapılan HER değiştirici işlem
 * (POST/PUT/PATCH/DELETE) hedef şirketin denetim izine, personelin kimliğiyle yazılır: şirket
 * "destek ekibi ne yaptı" sorusunu sorgulayabilsin. bkz. kullanıcı direktifi - "Sistem" modülü
 * artık şirkete hiç girilmeden doğrudan platform panelinden yönetiliyor (bkz.
 * PlatformAdminController) - o ayrı denetim/bildirim mekanizması gerekmiyor, ayrıca her platform
 * yazımı zaten kendi audit kaydını PlatformAdminController içinde tutuyor.
 */
public class SupportAuditInterceptor implements HandlerInterceptor {

    private final AuditLogService auditLogService;

    public SupportAuditInterceptor(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)
                || !principal.support()) {
            return;
        }
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            return;
        }
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/auth/support/") || uri.equals("/api/auth/heartbeat")) {
            return; // başlangıç/bitiş kendi olaylarıyla kayıtlı; heartbeat bir iş değişikliği değil
        }
        auditLogService.record(
                AuditSeverity.WARNING,
                principal.companyId(),
                "SUPPORT_ACTION",
                "Destek oturumu: " + principal.username() + " → " + method + " " + uri + " (HTTP " + response.getStatus() + ")",
                "SupportSession",
                principal.sessionId(),
                principal.userId(),
                request.getRemoteAddr(),
                request.getHeader("User-Agent"),
                method,
                "PLATFORM",
                null,
                null,
                null);
    }
}
