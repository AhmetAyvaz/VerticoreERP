package com.serp.service.integration;

/**
 * bkz. "Integration Hub" talimatı - Strategy kalıbı. Her sağlayıcı ailesi (e-Dönüşüm, Iyzico, ...)
 * bunu türetir. Handler'ı OLMAYAN sağlayıcılar {@code SchemaOnlyProviders}'ta yalnız form şemasıyla
 * kayıtlıdır - {@code IntegrationProviderRegistry} ikisini birleştirir.
 */
public interface IntegrationProviderHandler {

    IntegrationProviderDefinition definition();

    default String providerCode() {
        return definition().providerCode();
    }

    /**
     * Bağlantı + kimlik doğrulama testi ("Ping"). Ağ çağrısı yapabilir. {@code IntegrationExecutor}
     * içinden çağrılır (süre + iz otomatik).
     */
    IntegrationResult healthCheck(IntegrationContext ctx);

    /** Bu handler {@code actionName} aksiyonunu gerçek olarak çalıştırabiliyor mu? */
    default boolean supportsAction(String actionName) {
        return false;
    }

    /** Gerçek downstream aksiyon. Varsayılan: bağlı değil. */
    default IntegrationResult execute(String actionName, IntegrationContext ctx, String payload) {
        return IntegrationResult.notWired(providerCode());
    }
}
