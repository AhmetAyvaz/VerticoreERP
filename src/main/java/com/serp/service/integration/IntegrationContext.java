package com.serp.service.integration;

import com.serp.domain.integration.IntegrationCategory;
import java.math.BigDecimal;
import java.util.Map;

/**
 * bkz. "Integration Hub" talimatı - bir handler'a geçirilen çözülmüş yapılandırma. Sırlar
 * ÇÖZÜLMÜŞ haldedir (yalnız bellekte); asla loglanmaz / DTO'ya konmaz.
 */
public record IntegrationContext(
        Long companyId,
        Long configId,
        IntegrationCategory category,
        String providerCode,
        boolean testMode,
        /** credentials + settings birleşik, sırlar çözülmüş. */
        Map<String, String> values) {

    public String get(String key) {
        return values.get(key);
    }

    public String get(String key, String dflt) {
        String v = values.get(key);
        return v == null || v.isBlank() ? dflt : v;
    }

    public int getInt(String key, int dflt) {
        try {
            String v = values.get(key);
            return v == null || v.isBlank() ? dflt : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    public boolean getBool(String key, boolean dflt) {
        String v = values.get(key);
        return v == null || v.isBlank() ? dflt : Boolean.parseBoolean(v.trim());
    }

    public BigDecimal getDecimal(String key, BigDecimal dflt) {
        try {
            String v = values.get(key);
            return v == null || v.isBlank() ? dflt : new BigDecimal(v.trim());
        } catch (NumberFormatException e) {
            return dflt;
        }
    }
}
