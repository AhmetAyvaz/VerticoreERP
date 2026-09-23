package com.serp.migration;

import com.serp.security.rbac.PermissionCatalog;
import com.serp.security.rbac.PermissionCatalog.Action;
import com.serp.security.rbac.PermissionCatalog.Page;
import com.serp.security.rbac.PermissionCatalogWriter;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * madde 242 kapanış planı adım 4 (test.md SIS-02/SIS-03) - iki paralel yetki sistemini TEK izin ağacında birleştirir.
 * Mevcut kullanıcıların bugünkü erişimi korunur, "modüldeki tek alt izin = modülün tüm API'si" sızıntısı taşınmaz.
 *
 * <ol>
 *   <li>{@link PermissionCatalog} (tek kaynak) {@code permissions} tablosuna yazılır.</li>
 *   <li>Eski BTN_* anahtarları yeni karşılıklarına eşlenir.</li>
 *   <li>Mevcut SAYFA atamaları: eski kuralda bir sayfa anahtarı görüntüle + düzenle veriyordu - o sayfanın onay
 *       dışı butonları açıkça eklenir (yalnızca O sayfa; başka sayfalara sızan yetki taşınmaz).</li>
 *   <li>Eski {@code role_module_permissions} satırları (VIEW → ekranlar, EDIT → + onay dışı butonlar, APPROVE → tüm
 *       butonlar) aynı şirketteki aynı kodlu sistem rolüne yazılır.</li>
 *   <li>MODÜL anahtarı artık modüldeki özel yetkileri (e-Defter imza/gönderim, fiyat override) de kapsar. Eskiden
 *       bunlar ayrıca verilmek zorundaydı; modül anahtarı olup bu özel yetkilerin bir kısmına SAHİP OLMAYAN roller
 *       (ör. Muhasebeci - e-Defter imzalayamaz, görev ayrılığı) için modül anahtarı ekran + standart buton
 *       listesine açılır, yalnızca açıkça sahip olunan özel yetkiler kalır.</li>
 *   <li>Katalog dışı düğümler silinir; {@code role_module_permissions} tablosu kaldırılır.</li>
 * </ol>
 */
@Component
public class V238__rbac_unified_permission_catalog extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V238__rbac_unified_permission_catalog.class);

    /** Eski buton anahtarı → yeni karşılığı (null = karşılığı yok, düşürülür). */
    private static final Map<String, String> LEGACY_BUTTONS = new LinkedHashMap<>();

    static {
        LEGACY_BUTTONS.put("BTN_INVOICE_DELETE", "SALES.INVOICES.DELETE");
        LEGACY_BUTTONS.put("BTN_INVOICE_SEND_GIB", "SALES.INVOICES.SEND_GIB");
        LEGACY_BUTTONS.put("BTN_JOURNAL_POST", "ACCOUNTING.JOURNAL_ENTRIES.POST");
        LEGACY_BUTTONS.put("BTN_PAYMENT_CANCEL", "FINANCE.TRANSACTIONS.CANCEL");
        LEGACY_BUTTONS.put("BTN_USER_INVITE", "USERS.LIST.INVITE");
        LEGACY_BUTTONS.put("BTN_USER_FORCE_LOGOUT", "USERS.LIST.FORCE_LOGOUT");
    }

    /** Eski kuralda APPROVE seviyesi isteyen işlemler (RbacGuardInterceptor#resolveLevel: approve/post/close/...). */
    private static final Set<Action> APPROVE_LEVEL = Set.of(Action.APPROVE, Action.POST);

    @Override
    public void migrate(Context context) throws Exception {
        Connection c = context.getConnection();
        Map<String, Long> ids = PermissionCatalogWriter.upsert(c);

        int legacyButtons = migrateLegacyButtons(c, ids);
        int pageExpansions = expandPageGrants(c, ids);
        int matrixGrants = migrateLegacyMatrix(c, ids);
        int restrictedModules = openRestrictedModuleGrants(c, ids);
        int deleted = deleteNonCatalogNodes(c);
        try (PreparedStatement drop = c.prepareStatement("DROP TABLE IF EXISTS role_module_permissions")) {
            drop.execute();
        }
        log.info("V238 RBAC birleştirme: katalog={} düğüm, BTN eşleme={}, sayfa→buton={}, eski matris={}, "
                        + "kısıtlı modül açılımı={}, silinen düğüm={}",
                ids.size(), legacyButtons, pageExpansions, matrixGrants, restrictedModules, deleted);
    }

    private int migrateLegacyButtons(Connection c, Map<String, Long> ids) throws SQLException {
        int n = 0;
        for (Map.Entry<String, String> e : LEGACY_BUTTONS.entrySet()) {
            Long target = ids.get(e.getValue());
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO role_permissions (role_id, permission_id) SELECT rp.role_id, ? FROM role_permissions rp "
                            + "JOIN permissions p ON p.id = rp.permission_id WHERE p.\"key\" = ? ON CONFLICT DO NOTHING")) {
                ps.setLong(1, target);
                ps.setString(2, e.getKey());
                n += ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO user_permission_overrides (user_id, permission_id, granted) SELECT o.user_id, ?, o.granted "
                            + "FROM user_permission_overrides o JOIN permissions p ON p.id = o.permission_id "
                            + "WHERE p.\"key\" = ? ON CONFLICT DO NOTHING")) {
                ps.setLong(1, target);
                ps.setString(2, e.getKey());
                n += ps.executeUpdate();
            }
        }
        return n;
    }

    private int expandPageGrants(Connection c, Map<String, Long> ids) throws SQLException {
        int n = 0;
        List<long[]> roleGrants = new ArrayList<>();
        List<String> roleGrantKeys = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                        "SELECT rp.role_id, p.\"key\" FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id "
                                + "WHERE p.level = 'PAGE'");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                roleGrants.add(new long[] {rs.getLong(1)});
                roleGrantKeys.add(rs.getString(2));
            }
        }
        for (int i = 0; i < roleGrants.size(); i++) {
            Page page = PermissionCatalog.page(roleGrantKeys.get(i)).orElse(null);
            if (page == null) {
                continue;
            }
            for (Action a : page.actions()) {
                if (!APPROVE_LEVEL.contains(a)) {
                    n += grantRole(c, roleGrants.get(i)[0], ids.get(page.actionKey(a)));
                }
            }
        }
        List<long[]> userGrants = new ArrayList<>();
        List<String> userGrantKeys = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                        "SELECT o.user_id, p.\"key\" FROM user_permission_overrides o JOIN permissions p ON p.id = o.permission_id "
                                + "WHERE p.level = 'PAGE' AND o.granted");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                userGrants.add(new long[] {rs.getLong(1)});
                userGrantKeys.add(rs.getString(2));
            }
        }
        for (int i = 0; i < userGrants.size(); i++) {
            Page page = PermissionCatalog.page(userGrantKeys.get(i)).orElse(null);
            if (page == null) {
                continue;
            }
            for (Action a : page.actions()) {
                if (!APPROVE_LEVEL.contains(a)) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO user_permission_overrides (user_id, permission_id, granted) VALUES (?, ?, true) "
                                    + "ON CONFLICT DO NOTHING")) {
                        ps.setLong(1, userGrants.get(i)[0]);
                        ps.setLong(2, ids.get(page.actionKey(a)));
                        n += ps.executeUpdate();
                    }
                }
            }
        }
        return n;
    }

    private int migrateLegacyMatrix(Connection c, Map<String, Long> ids) throws SQLException {
        boolean exists;
        try (PreparedStatement ps = c.prepareStatement("SELECT to_regclass('public.role_module_permissions') IS NOT NULL");
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            exists = rs.getBoolean(1);
        }
        if (!exists) {
            return 0;
        }
        int n = 0;
        try (PreparedStatement ps = c.prepareStatement(
                        "SELECT m.company_id, m.role, m.module, COALESCE(m.can_view, false), COALESCE(m.can_edit, false), "
                                + "COALESCE(m.can_approve, false), r.id FROM role_module_permissions m "
                                + "JOIN roles r ON r.company_id = m.company_id AND r.code = m.role WHERE m.role <> 'ADMIN'");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String legacyModule = rs.getString(3);
                boolean view = rs.getBoolean(4);
                boolean edit = rs.getBoolean(5);
                boolean approve = rs.getBoolean(6);
                long roleId = rs.getLong(7);
                if (!view && !edit && !approve) {
                    continue;
                }
                for (Page page : pagesOfLegacyModule(legacyModule)) {
                    n += grantRole(c, roleId, ids.get(page.key()));
                    for (Action a : page.actions()) {
                        if (approve || edit && !APPROVE_LEVEL.contains(a)) {
                            n += grantRole(c, roleId, ids.get(page.actionKey(a)));
                        }
                    }
                }
            }
        }
        return n;
    }

    /** Eski ErpModule → katalog modülleri (SYSTEM eskiden kullanıcı yönetimini de kapsıyordu). */
    private static List<Page> pagesOfLegacyModule(String legacyModule) {
        Set<String> modules = "SYSTEM".equals(legacyModule) ? Set.of("SYSTEM", "USERS") : Set.of(legacyModule);
        return PermissionCatalog.PAGES.stream().filter(p -> modules.contains(p.module())).toList();
    }

    private int openRestrictedModuleGrants(Connection c, Map<String, Long> ids) throws SQLException {
        int n = 0;
        // Yalnızca eskiden de AÇIKÇA verilmesi gereken özel yetkiler (servis kodunda birebir anahtar kontrolü).
        // SYSTEM.SENSITIVE_PARAMETERS eskiden modül anahtarıyla (APPROVE) zaten gelen bir yetkiydi - modül kalır.
        Map<String, List<String>> legacyExplicitSpecials = Map.of(
                "EDEFTER", List.of("EDEFTER.PRECHECK", "EDEFTER.NUMBER", "EDEFTER.GENERATE", "EDEFTER.SIGN",
                        "EDEFTER.SUBMIT", "EDEFTER.ARCHIVE", "EDEFTER.CORRECT", "EDEFTER.ADMIN"),
                "PRICING", List.of("CAN_OVERRIDE_CONTRACT_PRICE", "CAN_SELL_BELOW_MIN_PRICE"));
        for (Map.Entry<String, List<String>> entry : legacyExplicitSpecials.entrySet()) {
            String module = entry.getKey();
            List<String> specials = entry.getValue();
            List<Long> roles = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT role_id FROM role_permissions WHERE permission_id = ?")) {
                ps.setLong(1, ids.get(module));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        roles.add(rs.getLong(1));
                    }
                }
            }
            for (Long roleId : roles) {
                Set<String> held = new HashSet<>();
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT p.\"key\" FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id "
                                + "WHERE rp.role_id = ?")) {
                    ps.setLong(1, roleId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            held.add(rs.getString(1));
                        }
                    }
                }
                if (held.containsAll(specials)) {
                    continue; // tüm özel yetkilere zaten sahip - modül anahtarı olduğu gibi kalır
                }
                for (Page page : PermissionCatalog.PAGES) {
                    if (!page.module().equals(module)) {
                        continue;
                    }
                    n += grantRole(c, roleId, ids.get(page.key()));
                    for (Action a : page.actions()) {
                        n += grantRole(c, roleId, ids.get(page.actionKey(a)));
                    }
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "DELETE FROM role_permissions WHERE role_id = ? AND permission_id = ?")) {
                    ps.setLong(1, roleId);
                    ps.setLong(2, ids.get(module));
                    ps.executeUpdate();
                }
            }
        }
        return n;
    }

    private int deleteNonCatalogNodes(Connection c) throws SQLException {
        String[] keys = PermissionCatalog.nodes().stream().map(PermissionCatalog.Node::key).toArray(String[]::new);
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM permissions WHERE NOT (\"key\" = ANY (?))")) {
            ps.setArray(1, c.createArrayOf("varchar", keys));
            return ps.executeUpdate();
        }
    }

    private static int grantRole(Connection c, long roleId, Long permissionId) throws SQLException {
        if (permissionId == null) {
            return 0;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO role_permissions (role_id, permission_id) VALUES (?, ?) ON CONFLICT DO NOTHING")) {
            ps.setLong(1, roleId);
            ps.setLong(2, permissionId);
            return ps.executeUpdate();
        }
    }
}
