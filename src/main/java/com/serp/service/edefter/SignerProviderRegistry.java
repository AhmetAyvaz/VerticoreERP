package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationConfigService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - hangi {@link SignerProvider}'ın kullanılacağını belirler.
 *
 * <p>bkz. kullanıcı talebi ("Entegrasyonlar ekranı, veri tekrarı olmasın") - artık
 * {@code EDEFTER_SIGN_PROVIDER} sistem parametresi DEĞİL, Sistem > Entegrasyonlar'da
 * ({@link IntegrationCategory#EDEFTER}) aktif bir yapılandırma var mı diye bakılır: varsa
 * {@link IntegratorSignerProvider}, yoksa {@link NotConfiguredSignerProvider}.
 */
@Component
public class SignerProviderRegistry {

    private final Map<SignerProviderType, SignerProvider> byType = new EnumMap<>(SignerProviderType.class);
    private final IntegrationConfigService integrationConfigService;

    public SignerProviderRegistry(List<SignerProvider> providers, IntegrationConfigService integrationConfigService) {
        this.integrationConfigService = integrationConfigService;
        for (SignerProvider p : providers) {
            byType.put(p.type(), p);
        }
    }

    public SignerProvider resolve(Long companyId) {
        boolean active = integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER).isPresent();
        SignerProviderType type = active ? SignerProviderType.INTEGRATOR : SignerProviderType.NOT_CONFIGURED;
        return byType.getOrDefault(type, byType.get(SignerProviderType.NOT_CONFIGURED));
    }
}
