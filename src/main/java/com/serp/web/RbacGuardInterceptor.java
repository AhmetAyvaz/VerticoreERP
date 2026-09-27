package com.serp.web;

import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.rbac.ApiPermissionResolver;
import com.serp.security.rbac.ApiPermissionResolver.Requirement;
import com.serp.service.UserPermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Tüm /api/** isteklerinin yetki kapısı (madde 242 adım 4 - test.md SIS-02/SIS-03). Gereken izin
 * {@link ApiPermissionResolver}'dan (tek kaynak: {@code PermissionCatalog}), kullanıcının izinleri
 * {@link UserPermissionService#effectivePermissionKeys}'den (rol ağacı + kişiye özel istisnalar) gelir. Eski
 * {@code role_module_permissions} matrisi ve "modüldeki herhangi bir alt izin = modülün tüm API'si" kuralı
 * kaldırıldı: artık her uç kendi ekranının görüntüleme ya da buton iznini ister.
 */
public class RbacGuardInterceptor implements HandlerInterceptor {

    private final UserPermissionService userPermissionService;

    public RbacGuardInterceptor(UserPermissionService userPermissionService) {
        this.userPermissionService = userPermissionService;
    }

    /** Şirket paketi (kapalı modüller) kontrolü için; testlerde/yoksa null (kontrol atlanır). */
    private com.serp.service.CompanyEntitlementService entitlementService;

    public RbacGuardInterceptor(UserPermissionService userPermissionService, com.serp.service.CompanyEntitlementService entitlementService) {
        this.userPermissionService = userPermissionService;
        this.entitlementService = entitlementService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            return true; // kimliksiz uçlar SecurityConfig'te permitAll; diğerleri buraya ulaşmadan 401 alır
        }

        Map<String, String> params = new HashMap<>();
        String entity = request.getParameter("entity");
        if (entity != null) {
            params.put("entity", entity);
        }
        Requirement req = ApiPermissionResolver.resolve(request.getMethod(), request.getRequestURI(), params);
        if (req.kind() != ApiPermissionResolver.Kind.ANY_OF) {
            return true;
        }
        // Sistem modülü (parametre, akış, numaratör, entegrasyon, şirket profili) yalnızca platform ekibi (destek
        // oturumu VEYA dar kapsamlı yapılandırma erişimi) tarafından değiştirilir; şirket kullanıcıları okuyabilir
        // ama yazamaz.
        boolean readOnly = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        if (!readOnly && !principal.support() && !principal.configOnly() && req.keys().stream().anyMatch(k -> k.startsWith("SYSTEM."))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            String msg = "Bu ayar yalnızca platform ekibi tarafından değiştirilir. Değişiklik için destek ekibine başvurun.";
            response.getWriter().write("{\"error\":\"" + msg + "\",\"message\":\"" + msg + "\",\"errorCode\":\"PLATFORM_ONLY\"}");
            return false;
        }
        // Yapılandırma erişimi (configOnly): destek oturumundan farklı olarak şirketin "ortamına girmez" - yalnızca
        // SYSTEM.* uçlarına ve her zaman açık olan ortak uçlara (kendi profili, menü/parametre okuması) erişebilir.
        if (principal.configOnly() && (req.keys().isEmpty() || req.keys().stream().anyMatch(k -> !k.startsWith("SYSTEM.")))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            String msg = "Yapılandırma erişimi yalnızca Sistem ayarları için geçerlidir.";
            response.getWriter().write("{\"error\":\"" + msg + "\",\"message\":\"" + msg + "\",\"errorCode\":\"CONFIG_SCOPE_ONLY\"}");
            return false;
        }
        if (entitlementService != null && principal.companyId() != null && !req.keys().isEmpty()) {
            var disabled = entitlementService.disabledModules(principal.companyId());
            if (!disabled.isEmpty() && req.keys().stream().allMatch(k -> disabled.contains(k.contains(".") ? k.substring(0, k.indexOf('.')) : k))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                String msg = "Bu modül şirket paketinizde etkin değil.";
                response.getWriter().write("{\"error\":\"" + msg + "\",\"message\":\"" + msg + "\",\"errorCode\":\"MODULE_DISABLED\"}");
                return false;
            }
        }
        if (entitlementService != null && principal.companyId() != null && !req.keys().isEmpty()
                && req.keys().stream().allMatch(k -> entitlementService.isScreenDisabled(principal.companyId(), k))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            String msg = "Bu ekran şirket paketinizde etkin değil.";
            response.getWriter().write("{\"error\":\"" + msg + "\",\"message\":\"" + msg + "\",\"errorCode\":\"SCREEN_DISABLED\"}");
            return false;
        }
        if (userPermissionService.hasAny(principal.userId(), req.keys())) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        String message = "Bu işlem için yetkiniz yok (" + req.reason() + "). Gerekli izin: "
                + (req.keys().isEmpty() ? "yönetici" : String.join(" veya ", req.keys()));
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "'") + "\",\"message\":\""
                + message.replace("\"", "'") + "\",\"errorCode\":\"FORBIDDEN\"}");
        return false;
    }
}
