package com.serp.service.shipping;

import com.serp.service.integration.IntegrationContext;

/**
 * Sağlayıcı simülasyon kararı (kargo sağlayıcıları ortak). {@code simulate} alanı: "true" = zorla simülasyon, "false" = zorla gerçek, boş = OTOMATİK (kimlik bilgisi girilmemişse simülasyon, girilmişse
 * gerçek). Böylece kurum anahtarı Entegrasyonlar'a girdiği AN gerçek bağlantıya geçer; elle ayar gerekmez. Simülasyonda dış sisteme HİÇBİR çağrı yapılmaz.
 */
public final class Simulation {

    private Simulation() {}

    public static boolean active(IntegrationContext ctx, String... requiredKeys) {
        String flag = ctx.get("simulate", "").trim();
        if ("true".equalsIgnoreCase(flag)) {
            return true;
        }
        if ("false".equalsIgnoreCase(flag)) {
            return false;
        }
        for (String k : requiredKeys) {
            if (ctx.get(k, "").isBlank()) {
                return true;
            }
        }
        return false;
    }
}
