package com.serp.service.integration;

/**
 * bkz. "Integration Hub" talimatı - bir handler aksiyonunun / health-check'in sonucu.
 * {@code status} {@code integration_execution_logs.status} + {@code integration_configs.last_health_status}
 * ile aynı sözlüğü kullanır.
 */
public record IntegrationResult(
        String status,          // SUCCESS | FAILED | TIMEOUT | NOT_CONFIGURED | NOT_WIRED | AUTH_ERROR | UNREACHABLE
        Integer httpStatusCode,
        String responseBody,
        String errorMessage) {

    public boolean success() {
        return "SUCCESS".equals(status);
    }

    public static IntegrationResult ok(Integer httpStatus, String body) {
        return new IntegrationResult("SUCCESS", httpStatus, body, null);
    }

    public static IntegrationResult failed(Integer httpStatus, String body, String error) {
        return new IntegrationResult("FAILED", httpStatus, body, error);
    }

    public static IntegrationResult timeout(String error) {
        return new IntegrationResult("TIMEOUT", null, null, error);
    }

    public static IntegrationResult notConfigured(String error) {
        return new IntegrationResult("NOT_CONFIGURED", null, null, error);
    }

    public static IntegrationResult notWired(String providerCode) {
        return new IntegrationResult("NOT_WIRED", null, null,
                "Bu sağlayıcı (" + providerCode + ") yapılandırılabilir ve bağlantısı test edilebilir, "
                        + "ancak downstream iş mantığı (belge gönderimi / hareket çekme) henüz bağlı değildir.");
    }

    public static IntegrationResult unreachable(String error) {
        return new IntegrationResult("UNREACHABLE", null, null, error);
    }
}
