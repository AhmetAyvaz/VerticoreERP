package com.serp.migration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" talimatı 3 - Uyumsoft artık belge-tipi bazlı çoklu endpoint
 * kullanıyor: tek {@code serviceUrl} → {@code baseUrl} (host) + {@code basicIntegrationPath} +
 * {@code eArchivePath}. Mevcut UYUMSOFT yapılandırmalarının {@code settings_json}'u güncellenir:
 * eski {@code serviceUrl} varsa host'a indirgenip {@code baseUrl}'e yazılır, {@code /Services/...}
 * soneki path alanlarına taşınır.
 */
@Component
public class V149__uyumsoft_config_multi_endpoint extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V149__uyumsoft_config_multi_endpoint.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public void migrate(Context context) throws Exception {
        int updated = 0;
        try (Statement sel = context.getConnection().createStatement();
                ResultSet rs = sel.executeQuery(
                        "SELECT id, settings_json FROM integration_configs WHERE provider_code = 'UYUMSOFT'");
                PreparedStatement upd = context.getConnection()
                        .prepareStatement("UPDATE integration_configs SET settings_json = ?, updated_at = now() WHERE id = ?")) {
            while (rs.next()) {
                long id = rs.getLong("id");
                Map<String, String> s = read(rs.getString("settings_json"));
                String legacy = s.remove("serviceUrl");
                if (legacy != null && !legacy.isBlank() && (s.get("baseUrl") == null || s.get("baseUrl").isBlank())) {
                    String url = legacy.trim();
                    int svc = url.indexOf("/Services/");
                    if (svc > 0) {
                        String path = url.substring(svc);   // /Services/BasicIntegrationServer.svc
                        url = url.substring(0, svc);
                        if (path.toLowerCase(java.util.Locale.ROOT).contains("earchive")) {
                            s.putIfAbsent("eArchivePath", path);
                        } else {
                            s.putIfAbsent("basicIntegrationPath", path);
                        }
                    }
                    s.put("baseUrl", url);
                }
                s.remove("serviceUrl");
                upd.setString(1, JSON.writeValueAsString(s));
                upd.setLong(2, id);
                upd.addBatch();
                updated++;
            }
            upd.executeBatch();
        }
        log.info("V149: {} Uyumsoft yapılandırması çoklu-endpoint modeline taşındı.", updated);
    }

    private Map<String, String> read(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }
}
