package com.serp.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** DENETIM A3: belirteç HttpOnly çerezde; çerezle durum değiştiren istek özel başlıksız kabul edilmez (CSRF). */
class AuthTokensTest {

    private static MockHttpServletRequest req(String method, String uri) {
        MockHttpServletRequest r = new MockHttpServletRequest(method, uri);
        r.setCookies(new Cookie(AuthTokens.COOKIE, "jwt-value"));
        return r;
    }

    @Test
    void cookieAcceptedForGet_butPostNeedsClientHeader() {
        assertThat(AuthTokens.resolve(req("GET", "/api/x"))).isEqualTo("jwt-value");
        assertThat(AuthTokens.resolve(req("POST", "/api/x"))).isNull();
        MockHttpServletRequest post = req("POST", "/api/x");
        post.addHeader(AuthTokens.CLIENT_HEADER, "web");
        assertThat(AuthTokens.resolve(post)).isEqualTo("jwt-value");
    }

    @Test
    void bearerHeaderStillWorksWithoutCookieOrClientHeader() {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", "/api/x");
        r.addHeader("Authorization", "Bearer mobile-token");
        assertThat(AuthTokens.resolve(r)).isEqualTo("mobile-token");
    }

    @Test
    void writtenCookieIsHttpOnlySameSiteStrict_andClearedOnLogout() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        AuthTokens.writeCookie(new MockHttpServletRequest(), res, "abc", true, Duration.ofHours(8));
        String set = res.getHeader("Set-Cookie");
        assertThat(set).contains("serp_token=abc", "HttpOnly", "SameSite=Strict", "Path=/", "Max-Age=28800");
        MockHttpServletResponse out = new MockHttpServletResponse();
        AuthTokens.clearCookie(out);
        assertThat(out.getHeader("Set-Cookie")).contains("Max-Age=0");
        MockHttpServletResponse session = new MockHttpServletResponse();
        AuthTokens.writeCookie(new MockHttpServletRequest(), session, "abc", false, Duration.ofHours(8));
        assertThat(session.getHeader("Set-Cookie")).doesNotContain("Max-Age");
    }
}
