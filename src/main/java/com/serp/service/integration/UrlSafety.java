package com.serp.service.integration;

import com.serp.service.BusinessRuleViolationException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/** Entegrasyon adreslerinin sunucudan çağrılmadan önce doğrulanması (SSRF): yalnızca http/https; üretimde
 * (SERP_ENV=prod) loopback, özel ağ ve bağlantı-yerel adresler yasak (bulut meta veri ve iç servislere erişim engeli). */
public final class UrlSafety {

    private UrlSafety() {}

    public static void assertAllowed(String url) {
        if (url == null || url.isBlank()) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleViolationException("Geçersiz adres: " + url);
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")) || uri.getHost() == null) {
            throw new BusinessRuleViolationException("Adres http:// veya https:// ile başlamalıdır: " + url);
        }
        if (!isProduction()) {
            return;
        }
        if (scheme.equalsIgnoreCase("http")) {
            throw new BusinessRuleViolationException("Üretimde entegrasyon adresi https olmalıdır.");
        }
        try {
            for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
                if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()) {
                    throw new BusinessRuleViolationException("Entegrasyon adresi iç ağa/yerel makineye işaret edemez: " + uri.getHost());
                }
            }
        } catch (UnknownHostException e) {
            throw new BusinessRuleViolationException("Adres çözümlenemedi: " + uri.getHost());
        }
    }

    private static boolean isProduction() {
        String env = System.getProperty("serp.env", System.getenv("SERP_ENV"));
        return "prod".equalsIgnoreCase(env);
    }
}
