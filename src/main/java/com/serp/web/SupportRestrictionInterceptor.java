package com.serp.web;

import com.serp.security.AuthenticatedPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Destek oturumunda (platform personeli şirket adına çalışırken) yapılamayan işlemler: parola sıfırlama bağlantısı üretme,
 * parola/2FA değiştirme ve kullanıcı ele geçirmeye yol açabilecek işlemler. Bu işlemleri yalnızca şirketin kendi kullanıcısı yapar.
 */
public class SupportRestrictionInterceptor implements HandlerInterceptor {

    private static final Pattern BLOCKED = Pattern.compile(
            "^/api/users/(\\d+/reset-password-link|me/change-password|me/totp/.*|bulk/reinvite)$");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof AuthenticatedPrincipal p) || !p.support()) {
            return true;
        }
        if (!"GET".equals(request.getMethod()) && BLOCKED.matcher(request.getRequestURI()).matches()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            String msg = "Bu işlem destek oturumunda yapılamaz; şirketin kendi kullanıcısı yapmalıdır.";
            response.getWriter().write("{\"error\":\"" + msg + "\",\"message\":\"" + msg + "\",\"errorCode\":\"SUPPORT_RESTRICTED\"}");
            return false;
        }
        return true;
    }
}
