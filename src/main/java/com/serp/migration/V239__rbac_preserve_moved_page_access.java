package com.serp.migration;

import com.serp.security.rbac.PermissionCatalog;
import com.serp.security.rbac.PermissionCatalog.Action;
import com.serp.security.rbac.PermissionCatalog.Page;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * V238'in tamamlayıcısı (madde 242 adım 4). Eski yetki kapısı modülü API ÖNEKİNDEN çıkarıyordu: Depo Lokasyonları,
 * Şoförler ve Konsinye Sat/Al uçları {@code /api/inventory/**} altında olduğu için INVENTORY sayılıyor, kullanıcı
 * yönetimi ({@code /api/users|roles|audit-logs}) SYSTEM modülüyle de açılabiliyordu. Katalogda bu ekranlar ait
 * oldukları modüle (WMS, İK, Satış, Satın Alma, Kullanıcı Yönetimi) taşındı; bugün o modül anahtarına sahip rollerin
 * erişimi kaybolmasın diye aynı ekranlar (tüm butonlarıyla) açıkça verilir.
 */
@Component
public class V239__rbac_preserve_moved_page_access extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V239__rbac_preserve_moved_page_access.class);

    private static final Map<String, List<String>> MOVED_PAGES = Map.of(
            "INVENTORY", List.of("WMS.LOCATIONS", "HR.DRIVERS", "SALES.CONSIGNMENT_SETTLEMENT",
                    "PURCHASE.CONSIGNMENT_SETTLEMENT"),
            "SYSTEM", List.of("USERS.LIST", "USERS.ROLES", "USERS.AUDIT_LOGS", "USERS.SECURITY_SETTINGS"));

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        int n = 0;
        for (Map.Entry<String, List<String>> e : MOVED_PAGES.entrySet()) {
            for (String pageKey : e.getValue()) {
                Page page = PermissionCatalog.page(pageKey).orElseThrow();
                n += grantToModuleHolders(c, e.getKey(), page.key());
                for (Action a : page.actions()) {
                    n += grantToModuleHolders(c, e.getKey(), page.actionKey(a));
                }
            }
        }
        log.info("V239: taşınan ekranlar için {} izin eklendi", n);
    }

    private static int grantToModuleHolders(Connection c, String moduleKey, String permissionKey) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO role_permissions (role_id, permission_id) "
                        + "SELECT rp.role_id, target.id FROM role_permissions rp "
                        + "JOIN permissions m ON m.id = rp.permission_id AND m.\"key\" = ? "
                        + "JOIN permissions target ON target.\"key\" = ? "
                        + "ON CONFLICT DO NOTHING")) {
            ps.setString(1, moduleKey);
            ps.setString(2, permissionKey);
            return ps.executeUpdate();
        }
    }
}
