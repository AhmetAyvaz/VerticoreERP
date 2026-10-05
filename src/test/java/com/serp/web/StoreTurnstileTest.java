package com.serp.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.web.store.StoreException;
import com.serp.web.store.StoreTurnstile;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * bkz. Faz S / S11 - Turnstile. GERÇEK Cloudflare doğrulama ucuna karşı, Cloudflare'in test için herkese açık yayımladığı sahte anahtarlarla çalışır
 * (1x...AA = her jeton geçer, 2x...AA = her jeton reddedilir; gerçek sır değildir, bkz. Cloudflare Turnstile "Testing" belgesi).
 */
class StoreTurnstileTest {

    private static final String ALWAYS_PASS = "1x0000000000000000000000000000000AA";
    private static final String ALWAYS_FAIL = "2x0000000000000000000000000000000AA";

    private static MockHttpServletRequest withToken(String token) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        if (token != null) {
            r.addHeader("X-Captcha-Token", token);
        }
        return r;
    }

    @Test
    void disabledWhenSecretBlank_neverBlocks_andHidesSiteKey() {
        StoreTurnstile off = new StoreTurnstile("", "site-key-123456");
        assertThat(off.enabled()).isFalse();
        assertThat(off.siteKey()).isEmpty();
        off.require(withToken(null), "1.2.3.4"); // jeton olmasa da geçer
    }

    @Test
    void enabled_requiresToken_andVerifiesAgainstCloudflare() {
        StoreTurnstile pass = new StoreTurnstile(ALWAYS_PASS, "site-key-123456");
        assertThat(pass.siteKey()).isEqualTo("site-key-123456");
        assertThatThrownBy(() -> pass.require(withToken(null), null)).isInstanceOf(StoreException.class).hasMessageContaining("doğrulamasını tamamlayın");
        pass.require(withToken("XXXX.DUMMY.TOKEN.XXXX"), "1.2.3.4"); // gerçek ağ çağrısı: success=true

        StoreTurnstile fail = new StoreTurnstile(ALWAYS_FAIL, "site-key-123456");
        assertThatThrownBy(() -> fail.require(withToken("XXXX.DUMMY.TOKEN.XXXX"), "1.2.3.4")).isInstanceOf(StoreException.class).hasMessageContaining("başarısız");
    }

    @Test
    void oversizedToken_isRejectedWithoutCallingOut() {
        StoreTurnstile pass = new StoreTurnstile(ALWAYS_PASS, "site-key-123456");
        assertThatThrownBy(() -> pass.require(withToken("x".repeat(3000)), null)).isInstanceOf(StoreException.class);
    }
}
