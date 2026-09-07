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
 * Faz 2 - gerçek Uyumsoft e-Dönüşüm. e-SMM = Uyumsoft "Voucher" (/Services/VoucherIntegration),
 * e-Müstahsil = "ProducerReceipt" (/Services/ProducerReceiptIntegration). Resmi çıktı operasyonu
 * gerçek WSDL adına ({@code GetOutboxInvoiceView}) çekilir. Mevcut UYUMSOFT yapılandırmalarını günceller.
 */
@Component
public class V151__uyumsoft_smm_producer_endpoints extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V151__uyumsoft_smm_producer_endpoints.class);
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

                if (isBlank(s.get("eSmmPath")) || "/Services/ESmmIntegration".equals(s.get("eSmmPath"))) {
                    s.put("eSmmPath", "/Services/VoucherIntegration");
                }
                if (isBlank(s.get("eMustahsilPath"))) {
                    s.put("eMustahsilPath", "/Services/ProducerReceiptIntegration");
                }
                s.remove("eSmmOperation"); // artık sabit (SendVoucher / SendProducerReceipt)
                String off = s.get("officialOutputOperation");
                if (isBlank(off) || "GetXsltView".equals(off) || "GetOutputDocument".equals(off)) {
                    s.put("officialOutputOperation", "GetOutboxInvoiceView");
                }

                upd.setString(1, JSON.writeValueAsString(s));
                upd.setLong(2, id);
                upd.addBatch();
                updated++;
            }
            upd.executeBatch();
        }
        log.info("V151: {} Uyumsoft yapılandırması e-SMM/e-Müstahsil endpoint'lerine güncellendi.", updated);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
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
