package com.serp.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.security.SecretCrypto;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" talimatı - eski {@code E_INTEGRATION_*} system_parameters
 * (BASE_URL / API_KEY / WEBHOOK_SECRET / TIMEOUT_MS / IS_TEST_MODE) → tek bir
 * {@code integration_configs} satırı (category=E_TRANSFORMATION, provider=GENERIC). Sırlar
 * ({@code apiKey}, {@code webhookSecret}) çözülüp birleşik JSON blob olarak yeniden şifrelenir.
 * Parametreler system_parameters'tan silinir (katalogdan da çıkarıldı). Şirket başına.
 */
@Component
public class V147__migrate_e_integration_to_config extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V147__migrate_e_integration_to_config.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final SecretCrypto crypto;

    public V147__migrate_e_integration_to_config(@Value("${SERP_SECRET_KEY:}") String key) {
        this.crypto = new SecretCrypto(key);
    }

    @Override
    public void migrate(Context context) throws Exception {
        // şirket başına E_INTEGRATION_* değerlerini topla
        Map<Long, Map<String, String>> byCompany = new LinkedHashMap<>();
        try (Statement st = context.getConnection().createStatement();
                ResultSet rs = st.executeQuery(
                        "SELECT company_id, param_key, param_value FROM system_parameters "
                                + "WHERE param_key LIKE 'E\\_INTEGRATION\\_%'")) {
            while (rs.next()) {
                byCompany.computeIfAbsent(rs.getLong("company_id"), k -> new LinkedHashMap<>())
                        .put(rs.getString("param_key"), rs.getString("param_value"));
            }
        }

        int created = 0;
        try (PreparedStatement ins = context.getConnection().prepareStatement(
                "INSERT INTO integration_configs (company_id, category, provider_code, name, is_active, "
                        + "is_test_mode, credentials_json, settings_json, last_health_status, created_at) "
                        + "VALUES (?, 'E_TRANSFORMATION', 'GENERIC', 'e-Dönüşüm Entegratörü', ?, ?, ?, ?, 'UNKNOWN', now())")) {
            for (var e : byCompany.entrySet()) {
                Map<String, String> p = e.getValue();
                String baseUrl = nz(p.get("E_INTEGRATION_BASE_URL"));
                String apiKey = decrypt(nz(p.get("E_INTEGRATION_API_KEY")));
                String webhookSecret = decrypt(nz(p.get("E_INTEGRATION_WEBHOOK_SECRET")));
                String timeoutMs = p.getOrDefault("E_INTEGRATION_TIMEOUT_MS", "15000");
                boolean testMode = !"false".equalsIgnoreCase(nz(p.get("E_INTEGRATION_IS_TEST_MODE")));

                boolean anyValue = !baseUrl.isBlank() || !apiKey.isBlank() || !webhookSecret.isBlank();
                boolean active = anyValue; // yapılandırma yoksa pasif başlasın

                Map<String, String> settings = new LinkedHashMap<>();
                settings.put("baseUrl", baseUrl);
                settings.put("timeoutMs", timeoutMs);

                Map<String, String> creds = new LinkedHashMap<>();
                if (!apiKey.isBlank()) creds.put("apiKey", apiKey);
                if (!webhookSecret.isBlank()) creds.put("webhookSecret", webhookSecret);

                ins.setLong(1, e.getKey());
                ins.setBoolean(2, active);
                ins.setBoolean(3, testMode);
                ins.setString(4, creds.isEmpty() ? null : crypto.encrypt(JSON.writeValueAsString(creds)));
                ins.setString(5, JSON.writeValueAsString(settings));
                ins.addBatch();
                created++;
            }
            ins.executeBatch();
        }

        int deleted;
        try (Statement del = context.getConnection().createStatement()) {
            deleted = del.executeUpdate("DELETE FROM system_parameters WHERE param_key LIKE 'E\\_INTEGRATION\\_%'");
        }
        log.info("V147: {} şirket için e-Dönüşüm yapılandırması integration_configs'e taşındı; {} eski parametre silindi.",
                created, deleted);
    }

    private String decrypt(String v) {
        return SecretCrypto.isEncrypted(v) ? crypto.decrypt(v) : v;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
