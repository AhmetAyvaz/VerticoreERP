package com.serp.web;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.PermissionLevel;
import com.serp.domain.user.UserRole;
import com.serp.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * role_module_permissions'i fiilen uygulayan guard (bkz. serp-spec.md SS11
 * ve SS15 ek gorev 11). Faz 1'de henuz bir kimlik dogrulama katmani
 * (bkz. Faz 2/SS15 madde 12) olmadigindan, cagiran kimligi {@code
 * X-User-Role} header'i ile bildirir; header yoksa guard devre disi kalir
 * (auth eklendiginde bu header, gercek kullanicinin rolunden turetilecek
 * sekilde degistirilmelidir).
 */
public class RbacGuardInterceptor implements HandlerInterceptor {

    private static final String ROLE_HEADER = "X-User-Role";
    private static final String COMPANY_PARAM = "companyId";

    private final PermissionService permissionService;

    public RbacGuardInterceptor(PermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String roleHeader = request.getHeader(ROLE_HEADER);
        if (roleHeader == null || roleHeader.isBlank()) {
            return true;
        }

        UserRole role;
        try {
            role = UserRole.valueOf(roleHeader);
        } catch (IllegalArgumentException e) {
            return reject(response, HttpServletResponse.SC_BAD_REQUEST, "Gecersiz " + ROLE_HEADER + ": " + roleHeader);
        }

        ErpModule module = resolveModule(request.getRequestURI());
        if (module == null) {
            return true;
        }

        Long companyId = parseCompanyId(request.getParameter(COMPANY_PARAM));
        PermissionLevel level = resolveLevel(request.getMethod(), request.getRequestURI());

        if (!permissionService.hasPermission(companyId, role, module, level)) {
            return reject(
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "Bu islem icin yetkiniz yok: role=" + role + ", module=" + module + ", level=" + level);
        }
        return true;
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "'") + "\"}");
        return false;
    }

    private Long parseCompanyId(String raw) {
        if (raw == null) {
            return 1L;
        }
        try {
            return Long.valueOf(raw);
        } catch (NumberFormatException e) {
            return 1L;
        }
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
        if (uri.startsWith("/api/settings/")) {
            return ErpModule.SYSTEM;
        }
        // /api/delivery-notes, /api/returns: yon (SALES/PURCHASE) govde icinde
        // oldugundan URI'den cozumlenemiyor; Faz 1'de guard uygulanmiyor.
        return null;
    }

    private PermissionLevel resolveLevel(String method, String uri) {
        if (uri.endsWith("/approve")) {
            return PermissionLevel.APPROVE;
        }
        if ("GET".equalsIgnoreCase(method)) {
            return PermissionLevel.VIEW;
        }
        return PermissionLevel.EDIT;
    }
}
