package com.serp.web;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.PermissionLevel;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * role_module_permissions'i fiilen uygulayan guard (bkz. serp-spec.md SS11
 * ve SS15 ek gorev 11). Rol/sirket bilgisi artik JWT ile dogrulanmis
 * SecurityContext'ten okunur (bkz. SS15 ek gorev 12); /api/auth/** gibi
 * kimliksiz istekler zaten SecurityConfig tarafindan buraya ulasmadan
 * reddedilir, dolayisiyla burada authentication her zaman mevcuttur.
 */
public class RbacGuardInterceptor implements HandlerInterceptor {

    private final PermissionService permissionService;

    public RbacGuardInterceptor(PermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            return true;
        }

        ErpModule module = resolveModule(request.getRequestURI());
        if (module == null) {
            return true;
        }

        PermissionLevel level = resolveLevel(request.getMethod(), request.getRequestURI());

        if (!permissionService.hasPermission(principal.companyId(), principal.role(), module, level)) {
            return reject(
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "Bu islem icin yetkiniz yok: role=" + principal.role() + ", module=" + module + ", level=" + level);
        }
        return true;
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "'") + "\"}");
        return false;
    }

    private ErpModule resolveModule(String uri) {
        if (uri.startsWith("/api/sales/")) {
            return ErpModule.SALES;
        }
        if (uri.startsWith("/api/purchases/")) {
            return ErpModule.PURCHASE;
        }
        if (uri.startsWith("/api/inventory/")) {
            return ErpModule.INVENTORY;
        }
        if (uri.startsWith("/api/finance/")) {
            return ErpModule.FINANCE;
        }
        if (uri.startsWith("/api/accounting/")) {
            return ErpModule.ACCOUNTING;
        }
        // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
        // REFACTORING" bölüm 9 - yeni Kullanıcı Yönetimi uç noktaları da SYSTEM modülüne dahil.
        if (uri.startsWith("/api/settings/")
                || uri.startsWith("/api/users")
                || uri.startsWith("/api/roles")
                || uri.startsWith("/api/permissions")
                || uri.startsWith("/api/audit-logs")
                || uri.startsWith("/api/system/")) {
            return ErpModule.SYSTEM;
        }
        // /api/delivery-notes, /api/returns: yon (SALES/PURCHASE) govde icinde
        // oldugundan URI'den cozumlenemiyor; Faz 1'de guard uygulanmiyor.
        return null;
    }

    private PermissionLevel resolveLevel(String method, String uri) {
        // bkz. PHASE 1 (Muhasebe Altyapısı) - CONFLICT #3 çözümü: Yevmiye Fişi postalama
        // (/post) ve Mali Yıl kapatma/kilitleme/yeniden açma (/close, /lock, /reopen) da
        // "/approve" ile AYNI kritiklikte, mevcut üç-seviyeli (VIEW/EDIT/APPROVE) modele yeni
        // bir permission tablosu YAZMADAN eklendi.
        if (uri.endsWith("/approve")
                || uri.endsWith("/post")
                || uri.endsWith("/close")
                || uri.endsWith("/lock")
                || uri.endsWith("/reopen")) {
            return PermissionLevel.APPROVE;
        }
        if ("GET".equalsIgnoreCase(method)) {
            return PermissionLevel.VIEW;
        }
        return PermissionLevel.EDIT;
    }
}
