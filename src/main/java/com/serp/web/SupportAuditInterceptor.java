package com.serp.web;

import com.serp.domain.audit.AuditSeverity;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.AnnouncementService;
import com.serp.service.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Destek oturumunda VEYA yapılandırma erişiminde (platform yöneticisinin şirket adına girişi/ayar değişikliği)
 * yapılan HER değiştirici işlem (POST/PUT/PATCH/DELETE) hedef şirketin denetim izine, personelin kimliğiyle
 * yazılır: şirket "destek ekibi ne yaptı" sorusunu sorgulayabilsin. Yapılandırma erişiminde ayrıca şirkete
 * otomatik bir bildirim (duyuru) gider - kullanıcı destek oturumundan farklı olarak bunu anlık göremediği için.
 */
public class SupportAuditInterceptor implements HandlerInterceptor {

    private final AuditLogService auditLogService;
    private final AnnouncementService announcementService;

    public SupportAuditInterceptor(AuditLogService auditLogService, AnnouncementService announcementService) {
        this.auditLogService = auditLogService;
        this.announcementService = announcementService;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)
                || !(principal.support() || principal.configOnly())) {
            return;
        }
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            return;
        }
        String uri = request.getRequestURI();
        if (uri.startsWith("/api/auth/support/") || uri.startsWith("/api/auth/config/") || uri.equals("/api/auth/heartbeat")) {
            return; // başlangıç/bitiş kendi olaylarıyla kayıtlı; heartbeat bir iş değişikliği değil
        }
        String kind = principal.configOnly() ? "CONFIG_ACTION" : "SUPPORT_ACTION";
        String label = principal.configOnly() ? "Yapılandırma erişimi" : "Destek oturumu";
        auditLogService.record(
                AuditSeverity.WARNING,
                principal.companyId(),
                kind,
                label + ": " + principal.username() + " → " + method + " " + uri + " (HTTP " + response.getStatus() + ")",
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
        if (principal.configOnly() && response.getStatus() < 300) {
            announcementService.create("Sistem Ayarı Güncellendi",
                    "Platform ekibi bir sistem ayarınızı güncelledi (" + method + " " + uri + "). Sorunuz varsa destek ekibiyle iletişime geçin.",
                    "INFO", "COMPANY", String.valueOf(principal.companyId()), LocalDateTime.now(), LocalDateTime.now().plusDays(14),
                    principal.userId());
        }
    }
}
