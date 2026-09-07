package com.serp.service.integration;

import com.serp.domain.integration.IntegrationCategory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" talimatı - tüm sağlayıcı tanımlarını (handler'lı + şema-only) tek yerde
 * toplar. Frontend dinamik formu buradan gelen şema ile çizer.
 */
@Component
public class IntegrationProviderRegistry {

    private final Map<String, IntegrationProviderHandler> handlersByCode = new LinkedHashMap<>();
    private final Map<String, IntegrationProviderDefinition> definitionsByCode = new LinkedHashMap<>();

    public IntegrationProviderRegistry(List<IntegrationProviderHandler> handlers) {
        for (IntegrationProviderHandler h : handlers) {
            handlersByCode.put(h.providerCode(), h);
            definitionsByCode.put(h.providerCode(), h.definition());
        }
        for (IntegrationProviderDefinition d : SchemaOnlyProviders.ALL) {
            definitionsByCode.putIfAbsent(d.providerCode(), d);
        }
    }

    public List<IntegrationProviderDefinition> allDefinitions() {
        return new ArrayList<>(definitionsByCode.values());
    }

    public List<IntegrationProviderDefinition> definitionsForCategory(IntegrationCategory category) {
        return definitionsByCode.values().stream().filter(d -> d.category() == category).toList();
    }

    public Optional<IntegrationProviderDefinition> definition(String providerCode) {
        return Optional.ofNullable(definitionsByCode.get(providerCode));
    }

    public Optional<IntegrationProviderHandler> handler(String providerCode) {
        return Optional.ofNullable(handlersByCode.get(providerCode));
    }
}
