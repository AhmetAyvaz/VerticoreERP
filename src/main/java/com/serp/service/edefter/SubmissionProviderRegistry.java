package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import com.serp.domain.integration.IntegrationCategory;
import com.serp.service.integration.IntegrationConfigService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 8 - hangi {@link EdefterSubmissionProvider}'ın kullanılacağını
 * belirler.
 *
 * <p>bkz. kullanıcı talebi ("Entegrasyonlar ekranı, veri tekrarı olmasın") - artık
 * {@code EDEFTER_SUBMIT_PROVIDER} sistem parametresi DEĞİL, Sistem > Entegrasyonlar'da
 * ({@link IntegrationCategory#EDEFTER}) aktif bir yapılandırma var mı diye bakılır: varsa
 * {@link IntegratorSubmissionProvider} (PRIVATE_INTEGRATOR), yoksa {@link
 * NotConfiguredSubmissionProvider}. {@code environment} artık ayrı bir parametre değil - o
 * yapılandırmanın "Test Modu" onay kutusundan türetilir (TEST/PRODUCTION).
 */
@Component
public class SubmissionProviderRegistry {

    private final Map<SubmissionProviderType, EdefterSubmissionProvider> byType = new EnumMap<>(SubmissionProviderType.class);
    private final IntegrationConfigService integrationConfigService;

    public SubmissionProviderRegistry(List<EdefterSubmissionProvider> providers, IntegrationConfigService integrationConfigService) {
        this.integrationConfigService = integrationConfigService;
        for (EdefterSubmissionProvider p : providers) {
            byType.put(p.type(), p);
        }
    }

    public EdefterSubmissionProvider resolve(Long companyId) {
        boolean active = integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER).isPresent();
        SubmissionProviderType type = active ? SubmissionProviderType.PRIVATE_INTEGRATOR : SubmissionProviderType.NOT_CONFIGURED;
        return byType.getOrDefault(type, byType.get(SubmissionProviderType.NOT_CONFIGURED));
    }

    public String environment(Long companyId) {
        return integrationConfigService.resolveActive(companyId, IntegrationCategory.EDEFTER)
                .map(ctx -> ctx.testMode() ? "TEST" : "PRODUCTION")
                .orElse("TEST");
    }
}
