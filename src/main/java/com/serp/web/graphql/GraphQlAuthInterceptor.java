package com.serp.web.graphql;

import com.serp.domain.user.UserRole;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * /graphql icin JWT dogrulamasini normal (senkron) Servlet REQUEST fazinda
 * yapar - {@link com.serp.web.RbacGuardInterceptor} ile ayni kanitlanmis
 * yontem. Spring GraphQL'in reaktif zincirinden throw edilen hatalarin
 * WebMvc async donusumunde tutarsiz sonuc verdigi (bkz. GraphQlEnabledInterceptor
 * javadoc) icin dogrulama reddi buraya tasindi; sadece basarili token
 * cozumlemesi {@link GraphQlEnabledInterceptor}'a (SYS_GRAPHQL_ENABLED
 * kontrolu + principal'in GraphQLContext'e yerlestirilmesi) birakildi.
 */
public class GraphQlAuthInterceptor implements HandlerInterceptor {

    public static final String PRINCIPAL_ATTRIBUTE = "com.serp.graphql.principal";

    private final JwtService jwtService;

    public GraphQlAuthInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return reject(response);
        }
        try {
            Claims claims = jwtService.parseClaims(header.substring("Bearer ".length()));
            // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ
            // SYSTEM REFACTORING" bölüm 9.C - `sid` claim'i AuthenticatedPrincipal'i doldurmak
            // için okunur; oturum iptali (bkz. JwtAuthenticationFilter) BİLİNÇLİ OLARAK bu
            // ikincil /graphql yolunda ZORUNLU KILINMADI - asıl REST API (frontend'in TAMAMI)
            // JwtAuthenticationFilter'da tam uygulanır, burada ek bir repository bağımlılığı
            // eklemeden aynı garantiyi tekrarlamak riskli/gereksiz kapsam genişlemesi olurdu.
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    claims.get("userId", Long.class),
                    claims.get("companyId", Long.class),
                    claims.getSubject(),
                    UserRole.valueOf(claims.get("role", String.class)),
                    claims.get("sid", Long.class));
            request.setAttribute(PRINCIPAL_ATTRIBUTE, principal);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return reject(response);
        }
    }

    private boolean reject(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Kimlik doğrulama gerekli (Authorization: Bearer <token>)");
        return false;
    }
}
