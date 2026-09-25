package com.serp.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * Oturum belirteci taşıma: mobil {@code Authorization: Bearer}, web ise HttpOnly çerez ({@value #COOKIE}) kullanır (JS
 * belirteci okuyamaz → XSS ile çalınamaz). Çerezle gelen, durum değiştiren isteklerde (POST/PUT/PATCH/DELETE ve /graphql)
 * özel {@value #CLIENT_HEADER} başlığı zorunludur: başka bir site çerezi otomatik ekleyebilir ama özel başlığı ekleyemez
 * (SameSite=Strict'e ek CSRF savunması).
 */
public final class AuthTokens {

    public static final String COOKIE = "serp_token";
    public static final String CLIENT_HEADER = "X-SERP-Client";
    private static final String BEARER = "Bearer ";

    private AuthTokens() {}

    /** İstekteki belirteci döndürür; yoksa (ya da çerez CSRF kuralını karşılamıyorsa) null. */
    public static String resolve(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            return header.substring(BEARER.length());
        }
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie c : request.getCookies()) {
            if (COOKIE.equals(c.getName()) && !c.getValue().isBlank()) {
                return safeMethod(request) || hasClientHeader(request) ? c.getValue() : null;
            }
        }
        return null;
    }

    private static boolean safeMethod(HttpServletRequest r) {
        String m = r.getMethod();
        return "GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m);
    }

    private static boolean hasClientHeader(HttpServletRequest r) {
        String v = r.getHeader(CLIENT_HEADER);
        return v != null && !v.isBlank();
    }

    /** Web istemcisi mi (giriş yanıtında belirteç gövdeye değil çereze yazılır)? */
    public static boolean isWebClient(HttpServletRequest request) {
        return hasClientHeader(request);
    }

    public static void writeCookie(HttpServletRequest request, HttpServletResponse response, String token, boolean remember,
            Duration lifetime) {
        boolean secure = request.isSecure() || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
        ResponseCookie.ResponseCookieBuilder b = ResponseCookie.from(COOKIE, token)
                .httpOnly(true).secure(secure).sameSite("Strict").path("/");
        if (remember) {
            b.maxAge(lifetime); // "Beni hatırla": kalıcı çerez; değilse tarayıcı kapanınca düşen oturum çerezi
        }
        response.addHeader(HttpHeaders.SET_COOKIE, b.build().toString());
    }

    public static void clearCookie(HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE,
                ResponseCookie.from(COOKIE, "").httpOnly(true).sameSite("Strict").path("/").maxAge(0).build().toString());
    }
}
