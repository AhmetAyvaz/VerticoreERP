package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.SignerProviderType;
import com.serp.service.SystemParameterService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 127 FAZ 7 - şirketin {@code EDEFTER_SIGN_PROVIDER} parametresine göre
 * doğru {@link SignerProvider}'ı seçer. Tanımsız/eşleşmeyen → {@link
 * com.serp.domain.edefter.EdefterEnums.SignerProviderType#NOT_CONFIGURED}.
 */
@Component
public class SignerProviderRegistry {

    private final Map<SignerProviderType, SignerProvider> byType = new EnumMap<>(SignerProviderType.class);
    private final SystemParameterService systemParameterService;

    public SignerProviderRegistry(List<SignerProvider> providers, SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
        for (SignerProvider p : providers) {
            byType.put(p.type(), p);
        }
    }

    public SignerProvider resolve(Long companyId) {
        String raw = systemParameterService.getString(companyId, "EDEFTER_SIGN_PROVIDER", "NOT_CONFIGURED");
        SignerProviderType type;
        try {
            type = SignerProviderType.valueOf(raw.trim().toUpperCase());
        } catch (RuntimeException e) {
            type = SignerProviderType.NOT_CONFIGURED;
        }
        return byType.getOrDefault(type, byType.get(SignerProviderType.NOT_CONFIGURED));
    }
}
