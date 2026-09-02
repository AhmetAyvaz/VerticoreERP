package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SubmissionProviderType;
import com.serp.service.SystemParameterService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** bkz. PROGRESS madde 127 FAZ 8 - {@code EDEFTER_SUBMIT_PROVIDER}'a göre sağlayıcı seçimi. */
@Component
public class SubmissionProviderRegistry {

    private final Map<SubmissionProviderType, EdefterSubmissionProvider> byType = new EnumMap<>(SubmissionProviderType.class);
    private final SystemParameterService systemParameterService;

    public SubmissionProviderRegistry(List<EdefterSubmissionProvider> providers, SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
        for (EdefterSubmissionProvider p : providers) {
            byType.put(p.type(), p);
        }
    }

    public EdefterSubmissionProvider resolve(Long companyId) {
        String raw = systemParameterService.getString(companyId, "EDEFTER_SUBMIT_PROVIDER", "NOT_CONFIGURED");
        SubmissionProviderType type;
        try {
            type = SubmissionProviderType.valueOf(raw.trim().toUpperCase());
        } catch (RuntimeException e) {
            type = SubmissionProviderType.NOT_CONFIGURED;
        }
        return byType.getOrDefault(type, byType.get(SubmissionProviderType.NOT_CONFIGURED));
    }

    public String environment(Long companyId) {
        return systemParameterService.getString(companyId, "EDEFTER_ENVIRONMENT", "TEST");
    }
}
