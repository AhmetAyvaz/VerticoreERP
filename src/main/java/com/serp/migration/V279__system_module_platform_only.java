package com.serp.migration;

import com.serp.security.rbac.PermissionCatalogWriter;
import java.sql.Connection;
import java.sql.PreparedStatement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.stereotype.Component;

/**
 * Sistem modülü şirket uygulamasından kalktı (yapılandırma platform ekibinde). Ödeme Koşulları Finans'a taşındı:
 * eski SYSTEM.PAYMENT_TERMS sahiplerine FINANCE.PAYMENT_TERMS verilir; kaldırılan Sektörel Profil Sihirbazı
 * izinleri silinir (ON DELETE CASCADE rol/kişi bağlarını temizler).
 */
@Component
public class V279__system_module_platform_only extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        PermissionCatalogWriter.upsert(c);
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO role_permissions (role_id, permission_id) "
                        + "SELECT rp.role_id, n.id FROM role_permissions rp "
                        + "JOIN permissions o ON o.id = rp.permission_id AND o.\"key\" LIKE 'SYSTEM.PAYMENT_TERMS%' "
                        + "JOIN permissions n ON n.\"key\" = replace(o.\"key\", 'SYSTEM.', 'FINANCE.') "
                        + "ON CONFLICT DO NOTHING")) {
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "DELETE FROM permissions WHERE \"key\" LIKE 'SYSTEM.PAYMENT_TERMS%' OR \"key\" LIKE 'SYSTEM.PRESET_WIZARD%'")) {
            ps.executeUpdate();
        }
    }
}
