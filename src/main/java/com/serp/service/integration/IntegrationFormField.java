package com.serp.service.integration;

/**
 * bkz. "Integration Hub" talimatı - dinamik form alanı tanımı. Frontend seçilen sağlayıcının
 * alan şemasını {@code GET /api/settings/integrations/providers} ile alır ve input'ları buna
 * göre çizer. {@code secret=true} alanlar {@code credentials_json}'a şifreli yazılır ve
 * yanıtta maskelenir.
 */
public record IntegrationFormField(
        String key,
        String label,
        String type,          // text | password | url | number | checkbox
        boolean required,
        boolean secret,
        String defaultValue,
        String placeholder) {

    public static IntegrationFormField text(String key, String label, boolean required) {
        return new IntegrationFormField(key, label, "text", required, false, "", null);
    }

    public static IntegrationFormField secret(String key, String label, boolean required) {
        return new IntegrationFormField(key, label, "password", required, true, "", null);
    }

    public static IntegrationFormField url(String key, String label, boolean required, String placeholder) {
        return new IntegrationFormField(key, label, "url", required, false, "", placeholder);
    }

    public static IntegrationFormField number(String key, String label, String defaultValue) {
        return new IntegrationFormField(key, label, "number", false, false, defaultValue, null);
    }
}
