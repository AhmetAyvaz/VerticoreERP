package com.serp.service.integration;

import com.serp.domain.integration.IntegrationCategory;
import java.util.List;

/**
 * bkz. "Integration Hub" talimatı - bir entegrasyon sağlayıcısının kimliği + dinamik form şeması.
 * {@code wired=false} sağlayıcılar yapılandırılabilir + health-check edilebilir ama {@code execute()}
 * henüz gerçek downstream iş mantığına bağlı değildir (dürüstçe belirtilir).
 */
public record IntegrationProviderDefinition(
        String providerCode,
        IntegrationCategory category,
        String displayName,
        String description,
        List<IntegrationFormField> fields,
        boolean supportsHealthCheck,
        boolean wired) {

    public IntegrationFormField field(String key) {
        return fields.stream().filter(f -> f.key().equals(key)).findFirst().orElse(null);
    }

    public boolean isSecretField(String key) {
        IntegrationFormField f = field(key);
        return f != null && f.secret();
    }
}
