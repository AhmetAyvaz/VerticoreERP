package com.serp.migration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Uyumsoft bağlantı testi "UNREACHABLE / Bağlantı reddedildi" hatasının kök nedeni: yapılandırmadaki
 * host {@code efaturatest.uyumsoft.com.tr} DNS'te YOK (NXDOMAIN). Doğru test host'u TİRELİ:
 * {@code efatura-test.uyumsoft.com.tr}. Ayrıca servis yolu {@code /Services/BasicIntegrationServer.svc}
 * de yanlış (404) — Uyumsoft WCF servisi {@code /Services/Integration} (portType {@code IIntegration},
 * {@code .svc} uzantısı yok). Bu migration mevcut UYUMSOFT yapılandırmalarını düzeltir.
 */
@Component
public class V150__uyumsoft_correct_test_host_and_paths extends BaseJavaMigration {

    private static final Logger log =
            LoggerFactory.getLogger(V150__uyumsoft_correct_test_host_and_paths.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public void migrate(Context context) throws Exception {
        int updated = 0;
        try (Statement sel = context.getConnection().createStatement();
                ResultSet rs = sel.executeQuery(
                        "SELECT id, settings_json FROM integration_configs WHERE provider_code = 'UYUMSOFT'");
                PreparedStatement upd = context.getConnection().prepareStatement(
                        "UPDATE integration_configs SET settings_json = ?, updated_at = now() WHERE id = ?")) {
            while (rs.next()) {
                long id = rs.getLong("id");
                Map<String, String> s = read(rs.getString("settings_json"));

                // 1) host: efaturatest(.uyumsoft) → efatura-test(.uyumsoft) (tirenin eksikliği = NXDOMAIN)
                String base = s.get("baseUrl");
                if (base != null && base.toLowerCase(Locale.ROOT).contains("efaturatest.uyumsoft")) {
                    s.put("baseUrl", base.replace("efaturatest.uyumsoft", "efatura-test.uyumsoft"));
                }

                // 2) servis yolları: BasicIntegrationServer(.svc) / EArchiveServer(.svc) → /Services/Integration
                fixPath(s, "basicIntegrationPath");
                fixPath(s, "eArchivePath");

                // 3) e-İrsaliye yolu yoksa ekle
                s.putIfAbsent("eDespatchPath", "/Services/DespatchIntegration");

                // 4) var olmayan operasyon adlarını gerçek WSDL adlarıyla değiştir
                replaceIf(s, "queryOperation", "GetInvoiceStatus", "GetOutboxInvoiceStatusWithLogs");
                replaceIf(s, "officialOutputOperation", "GetOutputDocument", "GetXsltView");
                replaceIf(s, "officialOutputOperation", "", "GetXsltView");

                upd.setString(1, JSON.writeValueAsString(s));
                upd.setLong(2, id);
                upd.addBatch();
                updated++;
            }
            upd.executeBatch();
        }
        log.info("V150: {} Uyumsoft yapılandırması doğru test host'u / servis yollarına güncellendi.", updated);
    }

    private static void fixPath(Map<String, String> s, String key) {
        String p = s.get(key);
        if (p == null) {
            return;
        }
        String low = p.toLowerCase(Locale.ROOT);
        if (low.contains("basicintegrationserver") || low.contains("earchiveserver")
                || low.endsWith("/services/basicintegration") || low.equals("/services/integration.svc")) {
            s.put(key, "/Services/Integration");
        }
    }

    private static void replaceIf(Map<String, String> s, String key, String from, String to) {
        String v = s.get(key);
        if (v != null && v.trim().equals(from)) {
            s.put(key, to);
        }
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
